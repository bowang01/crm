package nz.co.fernwork.crm.invoicing.invoice;

/** Where an invoice is kept (docs/adr/0014). It never changes, also when the business connects Xero later. */
public enum InvoiceSource {
    /** Made in the business's Xero organisation, which is the source of truth. */
    XERO,
    /** Made in the CRM, for a business without Xero. The CRM has the only original. */
    CRM
}
