package nz.co.fernwork.crm.invoicing.provider;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * The only code that talks to Xero (docs/adr/0009). Plain HTTPS, no SDK. Every method either works or throws
 * {@link XeroException}; none logs a name, an address or a token.
 */
public interface XeroClient {

    /** False when connecting cannot work on this server (no app configured). */
    default boolean available() {
        return true;
    }

    /** True for the stand-in used on a development machine: it only pretends. */
    boolean local();

    /** The address the admin is sent to, to give consent. */
    String authorizationUrl(String redirectUri, String state);

    /** Swaps the code Xero sent back for tokens, and finds the organisation that was connected. */
    XeroTokens exchangeCode(String code, String redirectUri);

    /** New tokens for a refresh token. Xero replaces the refresh token on every use. */
    XeroTokens refresh(String refreshToken);

    /** The id of the contact with this email, when there is one. */
    Optional<String> findContactByEmail(String accessToken, String xeroTenantId, String email);

    /** Makes a contact and returns its id. REJECTED when Xero already has a contact with this name. */
    String createContact(
            String accessToken, String xeroTenantId, String name, Optional<String> email, Optional<String> phone);

    /** What the invoice form of the organisation offers: themes, accounts, tax rates, items and tracking. */
    XeroInvoiceSettings getInvoiceSettings(String accessToken, String xeroTenantId);

    /** One invoice with its lines; empty when Xero does not know the id. */
    Optional<XeroInvoiceDocument> getInvoice(String accessToken, String xeroTenantId, String invoiceId);

    /** Makes one sales invoice. The same idempotency key never makes a second one. */
    XeroInvoice createInvoice(String accessToken, String xeroTenantId, InvoiceDraft draft, String idempotencyKey);

    /** The invoices with these Xero ids (at most 40); ids Xero does not know are missing from the answer. */
    List<XeroInvoice> getInvoices(String accessToken, String xeroTenantId, List<String> invoiceIds);

    /** How many invoices one page of {@link #getChangedInvoices} holds. */
    int CHANGED_PAGE_SIZE = 100;

    /**
     * One page (from 1) of the sales invoices this app made that changed since the moment (If-Modified-Since,
     * docs/adr/0015). Invoices made in Xero itself or by other apps are not in it. {@code more} is true when the
     * page was full, so the next one may hold more.
     */
    ChangedInvoices getChangedInvoices(String accessToken, String xeroTenantId, Instant since, int page);

    record ChangedInvoices(List<XeroInvoice> invoices, boolean more) {}

    /** Moves an invoice to another of Xero's statuses. REJECTED when Xero does not allow it. */
    void changeInvoiceStatus(String accessToken, String xeroTenantId, String invoiceId, String status);

    /** Books a payment on an approved invoice. The same idempotency key is not booked twice. */
    void recordPayment(String accessToken, String xeroTenantId, PaymentDraft payment, String idempotencyKey);

    /** Money received on a bank account of the organisation. */
    record PaymentDraft(
            String invoiceId, String accountId, LocalDate date, BigDecimal amount, Optional<String> reference) {

        public PaymentDraft on(String otherInvoiceId) {
            return new PaymentDraft(otherInvoiceId, accountId, date, amount, reference);
        }
    }

    record XeroTokens(
            String refreshToken, String accessToken, long expiresInSeconds, Optional<Organisation> organisation) {}

    /** The Xero organisation of a connection. */
    record Organisation(String xeroTenantId, String name) {}

    /** A sales invoice to make. lineAmountTypes is Xero's word: Exclusive, Inclusive or NoTax. */
    record InvoiceDraft(
            String contactId,
            LocalDate date,
            LocalDate dueDate,
            String currency,
            Optional<String> reference,
            Optional<String> brandingThemeId,
            String lineAmountTypes,
            boolean approved,
            List<DraftLine> lines) {

        /** Xero's status for the new invoice. An approved one is in the accounts at once. */
        String status() {
            return approved ? "AUTHORISED" : "DRAFT";
        }
    }

    record DraftLine(
            Optional<String> itemCode,
            String description,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discountPercent,
            String accountCode,
            Optional<String> taxType,
            List<DraftTracking> tracking) {}

    record DraftTracking(String categoryId, String category, String optionId, String option) {}

    /** An invoice as Xero has it. */
    record XeroInvoice(
            String id,
            Optional<String> number,
            String status,
            LocalDate dueDate,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            BigDecimal amountDue,
            BigDecimal amountPaid) {

        public boolean is(String otherStatus) {
            return status.equals(otherStatus);
        }

        /** Nothing is paid or credited on it. */
        public boolean unpaid() {
            return amountDue.compareTo(total) == 0;
        }

        /** Nothing is due on a voided or deleted invoice. */
        public XeroInvoice withStatus(String newStatus) {
            boolean gone = "VOIDED".equals(newStatus) || "DELETED".equals(newStatus);
            return new XeroInvoice(
                    id,
                    number,
                    newStatus,
                    dueDate,
                    subtotal,
                    tax,
                    total,
                    gone ? BigDecimal.ZERO : amountDue,
                    amountPaid);
        }

        /** After a payment; Xero makes it PAID when nothing is left. */
        public XeroInvoice withPayment(BigDecimal amount) {
            BigDecimal left = amountDue.subtract(amount);
            return new XeroInvoice(
                    id,
                    number,
                    left.signum() == 0 ? "PAID" : status,
                    dueDate,
                    subtotal,
                    tax,
                    total,
                    left,
                    amountPaid.add(amount));
        }
    }
}
