import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import dayjs from "dayjs";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { LeadResponse, QuoteResponse } from "../api/generated/model";
import { abc, mockApi, sessionIn, tom } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 20, total: items.length });

const lead: LeadResponse = {
  id: "l-1",
  name: "Deck",
  personName: "Aroha Smith",
  customer: { id: "c-1", name: "Aroha Smith", mayOpen: true },
  stage: { id: "s-new", name: "New", color: "blue", needsQuote: false },
  hasQuote: false,
  source: { id: "src-1", name: "Email", thirdParty: false },
  privacyNoticeStatus: "NOT_REQUIRED",
  owner: { id: tom.id, name: tom.displayName },
  createdAt: "2026-12-18T22:00:00Z",
  updatedAt: "2026-12-18T22:00:00Z",
  version: 2,
};

const quote: QuoteResponse = {
  id: "q-1",
  answerToken: "token-q-1",
  number: "Q-1",
  title: "Deck",
  status: "SENT",
  issueDate: "2026-12-19",
  validUntil: "2027-01-18",
  gstRate: 0.15,
  subtotalExclGst: 20.06,
  gstAmount: 3.01,
  totalInclGst: 23.07,
  lead: { id: lead.id, name: lead.name, mayOpen: true },
  customer: { id: "c-1", name: "Aroha Smith", mayOpen: true },
  owner: { id: tom.id, name: tom.displayName },
  lines: [
    {
      lineNo: 1,
      serviceId: "sv-1",
      description: "Labour, per hour",
      quantity: 1.005,
      unitPrice: 10.01,
      lineTotal: 10.06,
    },
    { lineNo: 2, description: "Call-out", quantity: 2, unitPrice: 5, lineTotal: 10 },
  ],
  createdAt: "2026-12-19T01:00:00Z",
  version: 0,
};

const settings = {
  "GET /api/v1/tenant-settings/billing": {
    body: {
      quotePrefix: "Q-",
      nextQuoteNumber: 1,
      quoteValidDays: 30,
      invoicePrefix: "INV-",
      nextInvoiceNumber: 1,
      paymentDays: 20,
      version: 0,
    },
  },
  "GET /api/v1/tenant-settings/profile": {
    body: {
      name: abc.name,
      gstRegistered: true,
      timeZone: "Pacific/Auckland",
      currency: "NZD",
      version: 0,
    },
  },
  "GET /api/v1/services": {
    body: page([
      { id: "sv-1", name: "Labour", unit: "hour", unitPrice: 85, active: true, version: 0 },
    ]),
  },
  "GET /api/v1/quote-packages": { body: page([]) },
};

describe("quotes", () => {
  it("are written on a lead with the totals the server will calculate, and sent", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
      "GET /api/v1/lifecycle-stages": { body: [] },
      "GET /api/v1/leads/l-1": { body: lead },
      "GET /api/v1/leads/l-1/stage-history": { body: page([]) },
      "GET /api/v1/quotes": { body: page([]) },
      "GET /api/v1/quotes/q-1": { body: quote },
      ...settings,
      "POST /api/v1/quotes": (body) => {
        sent = body;
        return { status: 201, body: quote };
      },
    });
    renderApp("/leads/l-1");

    expect(await screen.findByText("No quotes yet")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Create quote" }));
    const dialog = await screen.findByRole("dialog");

    // The first line is the job; a service from the price list replaces it when it is still empty
    const price = within(dialog).getByRole("textbox", { name: "Price, excl. GST" });
    await userEvent.type(price, "100");
    await userEvent.click(within(dialog).getByRole("button", { name: "Add line" }));
    const descriptions = within(dialog).getAllByRole("textbox", { name: "Description" });
    await userEvent.type(descriptions[1] as HTMLElement, "Call-out");
    const quantities = within(dialog).getAllByRole("textbox", { name: "Quantity" });
    await userEvent.clear(quantities[1] as HTMLElement);
    await userEvent.type(quantities[1] as HTMLElement, "2");
    const prices = within(dialog).getAllByRole("textbox", { name: "Price, excl. GST" });
    await userEvent.type(prices[1] as HTMLElement, "5.5");

    expect(within(dialog).getByText(/Total \(excl\. GST\)/)).toHaveTextContent("$111.00");
    expect(within(dialog).getByText(/GST \(15%\)/)).toHaveTextContent("$16.65");
    expect(within(dialog).getByText(/Total \(incl\. GST\)/)).toHaveTextContent("$127.65");

    await userEvent.click(within(dialog).getByRole("button", { name: "Send quote" }));
    await waitFor(() => {
      expect(sent).toEqual({
        leadId: "l-1",
        title: "Deck",
        validUntil: dayjs(
          new Intl.DateTimeFormat("en-CA", { timeZone: "Pacific/Auckland" }).format(new Date()),
        )
          .add(30, "day")
          .format("YYYY-MM-DD"),
        lines: [
          { description: "Deck", quantity: 1, unitPrice: 100 },
          { description: "Call-out", quantity: 2, unitPrice: 5.5 },
        ],
      });
    });
    expect(await screen.findByRole("heading", { name: "Quote Q-1" })).toBeInTheDocument();
  });

  it("show their lines and amounts as sent, and record the customer's answer", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
      "GET /api/v1/quotes/q-1": { body: quote },
      "PUT /api/v1/quotes/q-1/status": (body) => {
        sent = body;
        return { body: { ...quote, status: "ACCEPTED", version: 1 } };
      },
    });
    renderApp("/quotes/q-1");

    expect(await screen.findByRole("heading", { name: "Quote Q-1" })).toBeInTheDocument();
    expect(screen.getByText("Labour, per hour")).toBeInTheDocument();
    expect(screen.getByText("1.005")).toBeInTheDocument();
    expect(screen.getByText("$23.07")).toBeInTheDocument();
    expect(screen.getByText("GST (15%)")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Back to Deck" })).toHaveAttribute(
      "href",
      "/leads/l-1",
    );
    expect(screen.getByRole("link", { name: "Download PDF" })).toHaveAttribute(
      "href",
      "/api/v1/quotes/q-1/pdf",
    );

    await userEvent.click(screen.getByRole("button", { name: "Mark accepted" }));
    await waitFor(() => {
      expect(sent).toEqual({ status: "ACCEPTED", version: 0 });
    });
  });
});
