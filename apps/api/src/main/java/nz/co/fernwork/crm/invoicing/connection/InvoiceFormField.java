package nz.co.fernwork.crm.invoicing.connection;

/** The fields of the invoice form a business can hide, like the columns menu in Xero. The others always show. */
public enum InvoiceFormField {
    REFERENCE,
    BRANDING_THEME,
    ITEM,
    DISCOUNT,
    ACCOUNT,
    TAX_RATE,
    TAX_AMOUNT,
    TRACKING
}
