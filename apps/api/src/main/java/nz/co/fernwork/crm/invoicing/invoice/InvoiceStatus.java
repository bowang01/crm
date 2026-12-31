package nz.co.fernwork.crm.invoicing.invoice;

import java.util.Optional;

/** Where an invoice stands. CREATING and FAILED are the CRM's own; the rest are Xero's words. */
public enum InvoiceStatus {
    /** Saved in the CRM; the background job is making it in Xero. */
    CREATING,
    /** Xero refused it or could not be reached; a member can try again. */
    FAILED,
    DRAFT,
    SUBMITTED,
    AUTHORISED,
    PAID,
    VOIDED,
    DELETED;

    /** The status for a Xero status text; empty for one this version does not know. */
    static Optional<InvoiceStatus> fromXero(String xeroStatus) {
        return switch (xeroStatus) {
            case "DRAFT" -> Optional.of(DRAFT);
            case "SUBMITTED" -> Optional.of(SUBMITTED);
            case "AUTHORISED" -> Optional.of(AUTHORISED);
            case "PAID" -> Optional.of(PAID);
            case "VOIDED" -> Optional.of(VOIDED);
            case "DELETED" -> Optional.of(DELETED);
            default -> Optional.empty();
        };
    }

    /** The changes Xero allows. Paid is not chosen: Xero sets it when the payments cover the invoice. */
    boolean mayBecome(InvoiceStatus next) {
        return switch (this) {
            case DRAFT -> next == SUBMITTED || next == AUTHORISED || next == DELETED;
            case SUBMITTED -> next == AUTHORISED || next == DRAFT || next == DELETED;
            case AUTHORISED -> next == VOIDED;
            default -> false;
        };
    }

    /** Whether the hourly sync still asks Xero about invoices in this status. */
    boolean open() {
        return this == DRAFT || this == SUBMITTED || this == AUTHORISED;
    }
}
