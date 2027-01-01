package nz.co.fernwork.crm.shared.web;

import org.springframework.http.HttpStatus;

/** The error codes of docs/api-conventions.md, sent in the `code` field of Problem Details. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    TENANT_REQUIRED(HttpStatus.FORBIDDEN),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    CONFLICT(HttpStatus.CONFLICT),
    CONCURRENCY_CONFLICT(HttpStatus.CONFLICT),
    DUPLICATE_EMAIL(HttpStatus.CONFLICT),
    CUSTOMER_HAS_OPEN_WORK(HttpStatus.CONFLICT),
    LEAD_CLOSED(HttpStatus.CONFLICT),
    LEAD_WON(HttpStatus.CONFLICT),
    QUOTE_REQUIRED(HttpStatus.CONFLICT),
    CAMPAIGN_CONTENT_REQUIRED(HttpStatus.CONFLICT),
    CAMPAIGN_CONTACT_REQUIRED(HttpStatus.CONFLICT),
    CAMPAIGN_SENDER_UNAVAILABLE(HttpStatus.CONFLICT),
    CAMPAIGN_SEND_IN_PROGRESS(HttpStatus.CONFLICT),
    NAME_TAKEN(HttpStatus.CONFLICT),
    IN_USE(HttpStatus.CONFLICT),
    ONLY_ADMIN(HttpStatus.CONFLICT),
    CANNOT_DEACTIVATE_SELF(HttpStatus.CONFLICT),
    ALREADY_MEMBER(HttpStatus.CONFLICT),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS),
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),
    FILE_TYPE_NOT_ALLOWED(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    INTEGRATION_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE),
    XERO_NOT_CONNECTED(HttpStatus.CONFLICT),
    XERO_RECONNECT_NEEDED(HttpStatus.CONFLICT),
    XERO_REFUSED(HttpStatus.CONFLICT),
    XERO_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
    INVOICE_CHANGED(HttpStatus.CONFLICT),
    INVOICE_BUSY(HttpStatus.CONFLICT),
    INVOICE_HAS_PAYMENTS(HttpStatus.CONFLICT),
    INVOICE_GST_DETAILS(HttpStatus.CONFLICT),
    INVOICE_BUYER_DETAILS(HttpStatus.CONFLICT),
    INVOICE_SOURCE_CHANGED(HttpStatus.CONFLICT),
    /** The mail server refused or could not be reached when connecting the business mailbox (docs/adr/0018). */
    MAILBOX_SIGN_IN_FAILED(HttpStatus.UNPROCESSABLE_CONTENT),
    /** The business mailbox refused its password; nothing is sent until it is replaced (docs/adr/0018). */
    MAILBOX_NEEDS_RECONNECT(HttpStatus.CONFLICT),
    /** A set-up link that is unknown, used, replaced or expired (docs/adr/0017). */
    SETUP_LINK_INVALID(HttpStatus.GONE),
    /** A password reset link that is unknown, used, replaced or older than an hour (docs/adr/0023). */
    RESET_LINK_INVALID(HttpStatus.GONE),
    /** Uploads, integrations and member changes are closed in the demo business (docs/adr/0024). */
    DEMO_RESTRICTED(HttpStatus.FORBIDDEN),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
