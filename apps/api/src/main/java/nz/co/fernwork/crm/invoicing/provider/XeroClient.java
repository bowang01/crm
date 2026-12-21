package nz.co.fernwork.crm.invoicing.provider;

import java.math.BigDecimal;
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

    /** Makes one sales invoice. The same idempotency key never makes a second one. */
    XeroInvoice createInvoice(String accessToken, String xeroTenantId, InvoiceDraft draft, String idempotencyKey);

    /** The invoices with these Xero ids (at most 40); ids Xero does not know are missing from the answer. */
    List<XeroInvoice> getInvoices(String accessToken, String xeroTenantId, List<String> invoiceIds);

    record XeroTokens(
            String refreshToken, String accessToken, long expiresInSeconds, Optional<Organisation> organisation) {}

    /** The Xero organisation of a connection. */
    record Organisation(String xeroTenantId, String name) {}

    /** A sales invoice to make, amounts excluding GST. */
    record InvoiceDraft(
            String contactId,
            LocalDate date,
            LocalDate dueDate,
            String currency,
            String accountCode,
            String taxType,
            List<DraftLine> lines) {}

    record DraftLine(String description, BigDecimal quantity, BigDecimal unitPrice) {}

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
            BigDecimal amountPaid) {}
}
