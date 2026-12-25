import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router";
import { afterEach, expect, it, vi } from "vitest";
import type { XeroConnectionResponse } from "../api/generated/model";
import { AppProviders } from "../app/AppProviders";
import { createQueryClient } from "../app/queryClient";
import { mockApi } from "../test/mockApi";
import { XeroSettings } from "./XeroSettings";

afterEach(() => {
  vi.unstubAllGlobals();
});

it("asks before new invoices are made in the CRM, and keeps the other Xero settings", async () => {
  let connection: XeroConnectionResponse = {
    available: true,
    local: false,
    connected: true,
    status: "ACTIVE",
    organisationName: "Demo",
    salesAccountCode: "260",
    hiddenInvoiceFields: ["ITEM"],
    newInvoicesInXero: true,
    syncFailing: false,
    version: 3,
  };
  let sent: unknown;
  const put = (body: unknown) => {
    sent = body;
    connection = { ...connection, newInvoicesInXero: false, version: 4 };
    return { body: connection };
  };
  mockApi({
    "GET /api/v1/integrations/xero": () => ({ body: connection }),
    "PUT /api/v1/integrations/xero": put,
  });
  render(
    <AppProviders queryClient={createQueryClient()} env="test">
      <MemoryRouter>
        <XeroSettings />
      </MemoryRouter>
    </AppProviders>,
  );
  const user = userEvent.setup();

  await user.click(await screen.findByRole("switch"));
  const question = await screen.findByRole("dialog", { name: "Make new invoices in the CRM?" });
  expect(sent).toBeUndefined();
  await user.click(within(question).getByRole("button", { name: "Change" }));

  await waitFor(() => {
    expect(sent).toEqual({
      salesAccountCode: "260",
      hiddenInvoiceFields: ["ITEM"],
      newInvoicesInXero: false,
      version: 3,
    });
  });
  expect(await screen.findByText(/New invoices are made in the CRM/)).toBeInTheDocument();
});
