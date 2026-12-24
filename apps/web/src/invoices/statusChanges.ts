import type { ChangeInvoiceStatusRequestTo, InvoiceResponse } from "../api/generated/model";

export type StatusChange = Extract<
  ChangeInvoiceStatusRequestTo,
  "DRAFT" | "SUBMITTED" | "AUTHORISED" | "VOIDED" | "DELETED"
>;

/** Whether something can still be due: not on an invoice that is being made, failed, voided or deleted. */
export function hasAmountDue(invoice: Pick<InvoiceResponse, "status" | "amountDue">): boolean {
  return ["DRAFT", "SUBMITTED", "AUTHORISED"].includes(invoice.status) && invoice.amountDue > 0;
}

/** The statuses a member may move an invoice to: those Xero allows. Voiding needs an invoice without payments. */
export function statusChanges(
  invoice: Pick<InvoiceResponse, "status" | "amountDue" | "totalInclGst">,
): StatusChange[] {
  switch (invoice.status) {
    case "DRAFT":
      return ["AUTHORISED", "SUBMITTED", "DELETED"];
    case "SUBMITTED":
      return ["AUTHORISED", "DRAFT", "DELETED"];
    case "AUTHORISED":
      return invoice.amountDue === invoice.totalInclGst ? ["VOIDED"] : [];
    default:
      return [];
  }
}
