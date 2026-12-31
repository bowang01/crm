import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { ReactNode } from "react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { InvoiceResponse } from "../api/generated/model";
import { AppProviders } from "../app/AppProviders";
import { createQueryClient } from "../app/queryClient";
import { mockApi } from "../test/mockApi";
import { InvoiceActions } from "./InvoiceActions";
import { statusChanges } from "./statusChanges";
import { RecordPaymentModal } from "./RecordPaymentModal";

afterEach(() => {
  vi.unstubAllGlobals();
});

const invoice: InvoiceResponse = {
  id: "i-1",
  source: "XERO",
  projectId: "p-1",
  quoteId: "q-1",
  sharePercent: 100,
  status: "AUTHORISED",
  invoiceNumber: "INV-0007",
  issueDate: "2026-12-20",
  dueDate: "2027-01-10",
  subtotalExclGst: 1200,
  gstAmount: 180,
  totalInclGst: 1380,
  amountDue: 1380,
  amountPaid: 0,
  overdue: false,
  createdAt: "2026-12-20T00:00:00Z",
  version: 1,
};

function show(ui: ReactNode) {
  render(
    <AppProviders queryClient={createQueryClient()} env="test">
      <MemoryRouter>{ui}</MemoryRouter>
    </AppProviders>,
  );
}

describe("What can be done with an invoice", () => {
  it("follows the rules of Xero", () => {
    expect(statusChanges({ ...invoice, status: "DRAFT" })).toEqual([
      "AUTHORISED",
      "SUBMITTED",
      "DELETED",
    ]);
    expect(statusChanges({ ...invoice, status: "SUBMITTED" })).toContain("DRAFT");
    expect(statusChanges(invoice)).toEqual(["VOIDED"]);
    // With a payment it cannot be voided
    expect(statusChanges({ ...invoice, amountDue: 380 })).toEqual([]);
    expect(statusChanges({ ...invoice, status: "PAID", amountDue: 0 })).toEqual([]);
  });

  it("offers nothing to a role without the switches", async () => {
    mockApi({});
    show(<InvoiceActions invoice={invoice} />);
    await waitFor(() => {
      expect(screen.queryByRole("button")).not.toBeInTheDocument();
    });
  });
});

describe("Recording a payment", () => {
  it("refuses more than what is unpaid, asks first and sends what the member saw", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/invoices/i-1/payment-form": {
        body: {
          today: "2026-12-24",
          accountNeeded: true,
          accounts: [{ id: "bank-1", name: "Business account" }],
        },
      },
      "POST /api/v1/invoices/i-1/payments": (body) => {
        sent = body;
        return { body: { ...invoice, amountPaid: 1000, amountDue: 380 } };
      },
    });
    const onClose = vi.fn();
    show(<RecordPaymentModal invoice={invoice} onClose={onClose} />);
    const user = userEvent.setup();

    const amount = await screen.findByLabelText(/Amount paid/);
    await user.clear(amount);
    await user.type(amount, "2000");
    await user.click(screen.getByRole("button", { name: "Record payment" }));
    expect(
      await screen.findByText("No more than the $1,380.00 that is unpaid"),
    ).toBeInTheDocument();

    await user.clear(amount);
    await user.type(amount, "1000");
    await user.click(screen.getByRole("button", { name: "Record payment" }));
    const question = await screen.findByRole("dialog", { name: "Record this payment?" });
    expect(sent).toBeUndefined();
    await user.click(within(question).getByRole("button", { name: "Record payment" }));

    await waitFor(() => {
      expect(sent).toEqual({
        requestId: expect.any(String) as string,
        accountId: "bank-1",
        date: "2026-12-24",
        amount: 1000,
        amountDue: 1380,
      });
    });
    await waitFor(() => {
      expect(onClose).toHaveBeenCalled();
    });
  });
});

describe("An invoice made in the CRM", () => {
  const own: InvoiceResponse = { ...invoice, source: "CRM" };

  it("can be downloaded and emailed, but not changed once approved", async () => {
    mockApi({});
    show(<InvoiceActions invoice={own} project={{ id: "p-1", name: "Deck" }} />);
    await userEvent.click(await screen.findByRole("button"));
    expect(await screen.findByRole("menuitem", { name: "Download PDF" })).toHaveAttribute(
      "href",
      "/api/v1/invoices/i-1/pdf",
    );
    expect(screen.getByRole("menuitem", { name: "Email to customer" })).toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "Change" })).not.toBeInTheDocument();
  });

  it("takes a payment without a bank account from Xero", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/invoices/i-1/payment-form": {
        body: { today: "2026-12-24", accountNeeded: false, accounts: [] },
      },
      "POST /api/v1/invoices/i-1/payments": (body) => {
        sent = body;
        return { body: { ...own, status: "PAID", amountPaid: 1380, amountDue: 0 } };
      },
    });
    show(<RecordPaymentModal invoice={own} onClose={vi.fn()} />);
    const user = userEvent.setup();
    await user.click(await screen.findByRole("button", { name: "Record payment" }));
    const question = await screen.findByRole("dialog", { name: "Record this payment?" });
    await user.click(within(question).getByRole("button", { name: "Record payment" }));
    await waitFor(() => {
      expect(sent).toEqual({
        requestId: expect.any(String) as string,
        date: "2026-12-24",
        amount: 1380,
        amountDue: 1380,
      });
    });
  });
});
