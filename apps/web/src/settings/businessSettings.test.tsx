import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type {
  BillingSettingsResponse,
  CompanyProfileResponse,
  QuotePackageResponse,
  ServiceItemResponse,
  SessionResponse,
} from "../api/generated/model";
import { abc, mockApi, pathOf, problem, sessionIn } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

function adminSession(): SessionResponse {
  const session = sessionIn(abc, [abc]);
  const tenant = session.currentTenant;
  if (tenant === undefined) throw new Error("no tenant");
  return {
    ...session,
    currentTenant: {
      ...tenant,
      role: { ...tenant.role, name: "Admin", admin: true, scope: "ALL", canManageSettings: true },
    },
  };
}

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 100, total: items.length });

const profile: CompanyProfileResponse = {
  name: "ABC Builders",
  gstRegistered: false,
  timeZone: "Pacific/Auckland",
  currency: "NZD",
  version: 4,
};

const billing: BillingSettingsResponse = {
  quotePrefix: "Q-",
  nextQuoteNumber: 12,
  quoteValidDays: 30,
  invoicePrefix: "INV-",
  nextInvoiceNumber: 1,
  paymentDays: 20,
  version: 1,
};

function service(id: string, name: string, extra: Partial<ServiceItemResponse> = {}) {
  return {
    id,
    name,
    unitPrice: 85.5,
    active: true,
    inUse: false,
    lineCount: 0,
    version: 0,
    ...extra,
  } satisfies ServiceItemResponse;
}

describe("company profile and price list settings", () => {
  it("need a GST number when registered and refresh the business name", async () => {
    let sent: unknown;
    const fetchMock = mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/tenant-settings/profile": { body: profile },
      "PUT /api/v1/tenant-settings/profile": (body) => {
        sent = body;
        return { body: { ...profile, name: "ABC Builders Ltd", version: 5 } };
      },
    });
    renderApp("/settings/business");

    expect(await screen.findByText("Not registered")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Edit" }));
    const dialog = await screen.findByRole("dialog");
    const name = within(dialog).getByRole("textbox", { name: /Trading name/ });
    await userEvent.clear(name);
    await userEvent.type(name, " ABC Builders Ltd ");
    await userEvent.click(within(dialog).getByRole("switch", { name: /Registered for GST/ }));
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));
    expect(await within(dialog).findByText("Enter the GST number")).toBeInTheDocument();

    await userEvent.type(
      within(dialog).getByRole("textbox", { name: /GST number/ }),
      "123-456-789",
    );
    const sessionReads = () =>
      fetchMock.mock.calls.filter(([input]) => pathOf(input) === "/api/v1/session").length;
    const readsBefore = sessionReads();
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));

    await waitFor(() => {
      expect(sent).toMatchObject({
        name: "ABC Builders Ltd",
        gstRegistered: true,
        gstNumber: "123-456-789",
        legalName: "",
        version: 4,
      });
    });
    await waitFor(() => {
      expect(sessionReads()).toBeGreaterThan(readsBefore);
    });
  });

  it("show the next quote number and save the numbering", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/tenant-settings/billing": { body: billing },
      "PUT /api/v1/tenant-settings/billing": (body) => {
        sent = body;
        return { body: { ...billing, quotePrefix: "KB/", version: 2 } };
      },
    });
    renderApp("/settings/billing");

    expect(await screen.findByText("The next one will be Q-12.")).toBeInTheDocument();
    const prefixes = screen.getAllByRole("textbox", { name: /Number starts with/ });
    const quotePrefix = prefixes[0];
    if (quotePrefix === undefined) throw new Error("No quote prefix");
    await userEvent.clear(quotePrefix);
    await userEvent.type(quotePrefix, "KB/");
    expect(screen.getByText("The next one will be KB/12.")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Save" }));

    await waitFor(() => {
      expect(sent).toMatchObject({ quotePrefix: "KB/", nextQuoteNumber: 12, version: 1 });
    });
  });

  it("list services with prices and keep one in use from being deleted", async () => {
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/services": {
        body: page([service("sv-1", "Labour", { unit: "hour", inUse: true, lineCount: 1 })]),
      },
      "GET /api/v1/quote-packages": { body: page([]) },
      "POST /api/v1/services": problem(409, "NAME_TAKEN"),
    });
    renderApp("/settings/prices");

    const row = (await screen.findByText("Labour")).closest("tr");
    if (row === null) throw new Error("No row for Labour");
    expect(within(row).getByText("$85.50")).toBeInTheDocument();
    expect(within(row).getByText("1 line")).toBeInTheDocument();
    await userEvent.click(within(row).getByRole("button", { name: "Actions for Labour" }));
    expect(await screen.findByRole("menuitem", { name: "Delete" })).toBeDisabled();
    await userEvent.keyboard("{Escape}");

    await userEvent.click(screen.getByRole("button", { name: "Add service" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.type(within(dialog).getByRole("textbox", { name: /Name/ }), "labour");
    await userEvent.type(within(dialog).getByRole("textbox", { name: /Price/ }), "90");
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));
    expect(await within(dialog).findByText("This name is already used")).toBeInTheDocument();
  });

  it("build a standard quote from the price list", async () => {
    let sent: unknown;
    const created: QuotePackageResponse = {
      id: "qp-1",
      name: "Small job",
      lines: [],
      totalExclGst: 0,
      version: 0,
    };
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/services": { body: page([service("sv-1", "Labour")]) },
      "GET /api/v1/quote-packages": { body: page([]) },
      "POST /api/v1/quote-packages": (body) => {
        sent = body;
        return { status: 201, body: created };
      },
    });
    renderApp("/settings/prices");

    expect(await screen.findByText("No standard quotes yet")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Add standard quote" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.type(within(dialog).getByRole("textbox", { name: /Name/ }), "Small job");
    await userEvent.click(within(dialog).getByRole("combobox", { name: "Service" }));
    await userEvent.click(await screen.findByRole("option", { name: "Labour, $85.50" }));
    const quantity = within(dialog).getByRole("textbox", { name: "Quantity" });
    await userEvent.clear(quantity);
    await userEvent.type(quantity, "2.5");
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));

    await waitFor(() => {
      expect(sent).toEqual({ name: "Small job", lines: [{ serviceId: "sv-1", quantity: 2.5 }] });
    });
  });

  it("read the profile again after the numbering was saved, as they share one version", async () => {
    const fetchMock = mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/tenant-settings/profile": { body: profile },
      "GET /api/v1/tenant-settings/billing": { body: billing },
      "PUT /api/v1/tenant-settings/billing": {
        body: { ...billing, quotePrefix: "KB/", version: 2 },
      },
    });
    const profileReads = () =>
      fetchMock.mock.calls.filter(([input]) => pathOf(input) === "/api/v1/tenant-settings/profile")
        .length;
    renderApp("/settings/business");
    expect(await screen.findByText("Not registered")).toBeInTheDocument();
    expect(profileReads()).toBe(1);

    await userEvent.click(screen.getByRole("link", { name: "Quotes and invoices" }));
    const quotePrefix = (await screen.findAllByRole("textbox", { name: /Number starts with/ }))[0];
    if (quotePrefix === undefined) throw new Error("No quote prefix");
    await userEvent.clear(quotePrefix);
    await userEvent.type(quotePrefix, "KB/");
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("Quote and invoice settings saved")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("link", { name: "Company profile" }));

    await waitFor(() => {
      expect(profileReads()).toBe(2);
    });
  });

  it("keep a hidden service in a standard quote and mark it", async () => {
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/services": { body: page([service("sv-2", "Tiling")]) },
      "GET /api/v1/quote-packages": {
        body: page([
          {
            id: "qp-1",
            name: "Bathroom",
            lines: [
              {
                serviceId: "sv-1",
                serviceName: "Labour",
                unitPrice: 80,
                serviceActive: false,
                quantity: 2,
                lineTotal: 160,
              },
            ],
            totalExclGst: 160,
            version: 3,
          } satisfies QuotePackageResponse,
        ]),
      },
      "PUT /api/v1/quote-packages/qp-1": problem(409, "NAME_TAKEN"),
    });
    renderApp("/settings/prices");

    expect(await screen.findByText("2 × Labour")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Actions for Bathroom" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Edit" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByRole("combobox", { name: "Service" })).toHaveValue(
      "Labour (hidden)",
    );
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));
    expect(await within(dialog).findByText("This name is already used")).toBeInTheDocument();
  });
});
