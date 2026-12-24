package nz.co.fernwork.crm.invoicing.invoice;

/** How the amounts of the lines relate to GST; Xero's "Tax exclusive", "Tax inclusive" and "No tax". */
public enum InvoiceTaxMode {
    EXCLUSIVE("Exclusive"),
    INCLUSIVE("Inclusive"),
    NO_TAX("NoTax");

    private final String xeroName;

    InvoiceTaxMode(String xeroName) {
        this.xeroName = xeroName;
    }

    String xeroName() {
        return xeroName;
    }

    static InvoiceTaxMode fromXero(String name) {
        for (InvoiceTaxMode mode : values()) {
            if (mode.xeroName.equals(name)) {
                return mode;
            }
        }
        return EXCLUSIVE;
    }
}
