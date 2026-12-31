import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router";
import type {
  InvoiceFormResponse,
  InvoiceQuoteOptionResponse,
  ProjectResponse,
} from "../api/generated/model";
import { AppProviders } from "../app/AppProviders";
import { createQueryClient } from "../app/queryClient";
import { mockApi } from "../test/mockApi";
import { CreateInvoiceModal } from "./CreateInvoiceModal";

afterEach(() => {
  vi.unstubAllGlobals();
});

const project: ProjectResponse = {
  id: "p-1",
  name: "Deck build",
  customer: { id: "c-1", name: "Aroha Smith", mayOpen: true },
  stage: { id: "s-1", name: "Planned", color: "blue", completed: false },
  createdAt: "2026-12-18T22:00:00Z",
  updatedAt: "2026-12-18T22:00:00Z",
  version: 2,
};
const xero: InvoiceFormResponse = {
  source: "XERO",
  gstRegistered: true,
  bankAccountMissing: false,
  currency: "NZD",
  issueDate: "2026-12-24",
  paymentDays: 20,
  salesAccountCode: "200",
  hiddenFields: ["DISCOUNT"],
  brandingThemes: [{ id: "theme-1", name: "Standard" }],
  accounts: [{ code: "200", name: "Sales", taxType: "OUTPUT2" }],
  taxRates: [{ taxType: "OUTPUT2", name: "15% GST on Income", ratePercent: 15 }],
  items: [],
  trackingCategories: [{ id: "region", name: "Region", options: [{ id: "north", name: "North" }] }],
};
const quote: InvoiceQuoteOptionResponse = {
  id: "q-1",
  number: "Q-0007",
  title: "Deck",
  status: "ACCEPTED",
  issueDate: "2026-12-01",
  subtotalExclGst: 1000,
  totalInclGst: 1150,
  gstRate: 0.15,
  invoicedExclGst: 0,
  lines: [{ description: "Deck boards", quantity: 2, unitPrice: 500 }],
};

describe("The invoice form", () => {
  it("has the columns of the Xero organisation, warns above the quote and sends the lines", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/invoices/form": { body: xero },
      "GET /api/v1/invoices/quote-options": {
        body: { items: [quote], page: 1, pageSize: 100, total: 1 },
      },
      "POST /api/v1/invoices": (body) => {
        sent = body;
        return { status: 201, body: {} };
      },
    });
    const onClose = vi.fn();
    render(
      <AppProviders queryClient={createQueryClient()} env="test">
        <MemoryRouter>
          <CreateInvoiceModal project={project} onClose={onClose} />
        </MemoryRouter>
      </AppProviders>,
    );
    const user = userEvent.setup();

    const table = await screen.findByRole("table");
    expect(within(table).getByRole("columnheader", { name: "Region" })).toBeInTheDocument();
    expect(within(table).queryByRole("columnheader", { name: "Disc." })).not.toBeInTheDocument();
    expect(screen.getByLabelText("Contact")).toHaveValue("Aroha Smith");

    const price = within(table).getByRole("textbox", { name: "Price" });
    await user.clear(price);
    await user.type(price, "600");
    expect(
      await screen.findByText("This invoice is $200.00 more than the quote, excluding GST."),
    ).toBeInTheDocument();
    await user.click(within(table).getByRole("combobox", { name: "Region" }));
    await user.click(await screen.findByRole("option", { name: "North" }));
    await user.click(screen.getByRole("button", { name: "Approve" }));
    // Approving is for real, so it asks first
    const question = await screen.findByRole("dialog", { name: "Approve this invoice?" });
    expect(
      within(question).getByText(/The invoice of \$1,380\.00 for Aroha Smith/),
    ).toBeInTheDocument();
    expect(sent).toBeUndefined();
    await user.click(within(question).getByRole("button", { name: "Approve" }));

    await waitFor(() => {
      expect(sent).toEqual({
        source: "XERO",
        requestId: expect.any(String) as string,
        projectId: "p-1",
        quoteId: "q-1",
        issueDate: "2026-12-24",
        dueDate: "2027-01-13",
        reference: "Q-0007",
        brandingThemeId: "theme-1",
        taxMode: "EXCLUSIVE",
        approve: true,
        lines: [
          {
            description: "Deck boards",
            quantity: 2,
            unitPrice: 600,
            discountPercent: 0,
            accountCode: "200",
            taxType: "OUTPUT2",
            tracking: [{ categoryId: "region", optionId: "north" }],
          },
        ],
      });
    });
    // The panel closes itself first and tells the parent once it has slid out
    await waitFor(() => {
      expect(onClose).toHaveBeenCalled();
    });
  });

  it("saves a draft without asking", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/invoices/form": { body: xero },
      "GET /api/v1/invoices/quote-options": {
        body: { items: [quote], page: 1, pageSize: 100, total: 1 },
      },
      "POST /api/v1/invoices": (body) => {
        sent = body;
        return { status: 201, body: {} };
      },
    });
    render(
      <AppProviders queryClient={createQueryClient()} env="test">
        <MemoryRouter>
          <CreateInvoiceModal project={project} onClose={vi.fn()} />
        </MemoryRouter>
      </AppProviders>,
    );
    await userEvent.setup().click(await screen.findByRole("button", { name: "Save as draft" }));
    await waitFor(() => {
      expect(sent).toMatchObject({ approve: false, quoteId: "q-1" });
    });
  });
});
