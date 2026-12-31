# 0014 Invoices made in the CRM, for a business without Xero

- Date: 2026-12-25
- Status: Proposed

## Context

- ADR 0009 makes invoices only in Xero. A business that does its books another way could not invoice from a project
- New Zealand has no required invoice format since 1 April 2023, only "taxable supply information". Above $200: the seller's name and GST number, the date, what was supplied and the amount. Above $1,000 also who the buyer is: the name and one more detail, such as an address, phone number or email. The record may be made by any software. Source: Inland Revenue, "How tax invoices for GST work" and guide IR375
- An invoice in the CRM is then the only original. Xero kept the originals until now, so the CRM could hide or purge its copies freely

## Decision

- **Which one.** A business with a Xero connection, also one that needs reconnecting, makes its invoices in Xero; a business without one makes them in the CRM. An admin of a connected business can switch new invoices to the CRM and stay connected (`xero_connections.new_invoices_in_xero`, on by default); invoices already in Xero are still followed, and those made in the CRM are not copied to Xero. Nobody chooses per invoice, so there are never two number series in use by accident. A form that was open during the change is refused (INVOICE_SOURCE_CHANGED). Each invoice remembers where it was made (`source`), so connecting or disconnecting Xero later changes nothing for existing invoices
- **Same form, statuses and rules** as for Xero: Draft, Submitted, Authorised, Paid, Voided, Deleted. The Xero-only fields (item, account, branding theme, tracking) are left out, and the tax rates are 15% GST and none. A business that is not registered for GST can only make invoices without GST
- **Number at approval.** The number comes from the business's own numbering when the invoice is approved, in the same transaction, so drafts that are deleted leave no gaps
- **An approved invoice never changes.** At approval the business (name, GST number, address, bank account, note) and the buyer are copied into the invoice and the PDF is always written from that copy. A mistake is corrected by voiding it and making a new one. Drafts can be changed and deleted
- **Approval checks what the law asks for**: a GST number when the business is registered (INVOICE_GST_DETAILS), and above $1,000 the buyer's details (INVOICE_BUYER_DETAILS)
- **Payments** are rows of their own (`invoice_payments`), recorded by hand by roles with "record payments". One recorded by mistake can be removed
- **Sending** goes through the email window of the CRM with the PDF attached; approving never sends anything by itself
- **Keeping.** The privacy purge of a customer deletes drafts but keeps approved invoices, without their links to the customer, project and quote. Only admins find them after that. The seven-year period is not enforced: nothing deletes them afterwards
- The invoices of a tab can be saved as CSV for the accountant

## Consequences

- invoicing may use messaging, which defines `InvoiceAttachmentSource` and lets invoicing give the PDF
- No credit notes, online payment, bank feed, payment reminders or GST return. A business that needs these uses Xero
- An accountant should check the PDF before the first business relies on it
