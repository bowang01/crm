package nz.co.fernwork.crm.invoicing.connection;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * The Xero organisation a business connected (docs/adr/0009). At most one live row per business. The tokens
 * are stored encrypted; Xero replaces the refresh token on every use, so the row is locked while it is used.
 */
@Entity
@Table(name = "xero_connections")
class XeroConnection extends BaseEntity {

    static final String DEFAULT_ACCOUNT_CODE = "200";

    @Column(name = "xero_tenant_id", nullable = false, length = 40)
    private String xeroTenantId;

    @Column(name = "organisation_name", length = 200)
    private String organisationName;

    @Column(name = "refresh_token_encrypted")
    private String refreshTokenEncrypted;

    @Column(name = "access_token_encrypted")
    private String accessTokenEncrypted;

    @Column(name = "access_token_expires_at")
    private Instant accessTokenExpiresAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private XeroConnectionStatus status;

    @Column(name = "sales_account_code", nullable = false, length = 10)
    private String salesAccountCode;

    @Convert(converter = InvoiceFormFieldsConverter.class)
    @Column(name = "hidden_invoice_fields", nullable = false, length = 200)
    private List<InvoiceFormField> hiddenInvoiceFields = List.of();

    @Column(name = "new_invoices_in_xero", nullable = false)
    private boolean newInvoicesInXero = true;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    @Column(name = "connected_by_id", nullable = false, updatable = false)
    private UUID connectedById;

    protected XeroConnection() {}

    static XeroConnection connect(
            String xeroTenantId,
            Optional<String> organisationName,
            String refreshTokenEncrypted,
            String accessTokenEncrypted,
            Instant accessTokenExpiresAt,
            UUID connectedById,
            Instant now) {
        XeroConnection connection = new XeroConnection();
        connection.salesAccountCode = DEFAULT_ACCOUNT_CODE;
        connection.connectedById = connectedById;
        connection.reconnect(
                xeroTenantId, organisationName, refreshTokenEncrypted, accessTokenEncrypted, accessTokenExpiresAt, now);
        return connection;
    }

    /** Consent given again: new tokens, working again. */
    void reconnect(
            String xeroTenantId,
            Optional<String> organisationName,
            String refreshTokenEncrypted,
            String accessTokenEncrypted,
            Instant accessTokenExpiresAt,
            Instant now) {
        if (this.xeroTenantId != null && !this.xeroTenantId.equals(xeroTenantId)) {
            // Another organisation has its own chart of accounts
            this.salesAccountCode = DEFAULT_ACCOUNT_CODE;
        }
        this.xeroTenantId = xeroTenantId;
        this.organisationName = organisationName.orElse(null);
        this.refreshTokenEncrypted = refreshTokenEncrypted;
        this.accessTokenEncrypted = accessTokenEncrypted;
        this.accessTokenExpiresAt = accessTokenExpiresAt;
        this.status = XeroConnectionStatus.ACTIVE;
        this.connectedAt = now;
    }

    /** The refresh token is replaced on every use. */
    void storeTokens(String refreshTokenEncrypted, String accessTokenEncrypted, Instant expiresAt) {
        this.refreshTokenEncrypted = refreshTokenEncrypted;
        this.accessTokenEncrypted = accessTokenEncrypted;
        this.accessTokenExpiresAt = expiresAt;
    }

    void forgetAccessToken() {
        accessTokenEncrypted = null;
        accessTokenExpiresAt = null;
    }

    void markNeedsReconnect() {
        status = XeroConnectionStatus.NEEDS_RECONNECT;
        forgetAccessToken();
    }

    void changeSalesAccountCode(String code) {
        this.salesAccountCode = code;
    }

    void hideInvoiceFields(List<InvoiceFormField> fields) {
        this.hiddenInvoiceFields = InvoiceFormFieldsConverter.normalised(fields);
    }

    /** Where new invoices are made; those already in Xero are followed either way. */
    void makeNewInvoicesInXero(boolean inXero) {
        this.newInvoicesInXero = inXero;
    }

    void disconnect(Instant now) {
        refreshTokenEncrypted = null;
        forgetAccessToken();
        markDeleted(now);
    }

    Optional<String> usableAccessToken(Instant now, long marginSeconds) {
        if (accessTokenEncrypted == null
                || accessTokenExpiresAt == null
                || !accessTokenExpiresAt.isAfter(now.plusSeconds(marginSeconds))) {
            return Optional.empty();
        }
        return Optional.of(accessTokenEncrypted);
    }

    String getXeroTenantId() {
        return xeroTenantId;
    }

    Optional<String> getOrganisationName() {
        return Optional.ofNullable(organisationName);
    }

    XeroConnectionStatus getStatus() {
        return status;
    }

    Instant getConnectedAt() {
        return connectedAt;
    }

    String getSalesAccountCode() {
        return salesAccountCode;
    }

    List<InvoiceFormField> getHiddenInvoiceFields() {
        return hiddenInvoiceFields;
    }

    boolean isNewInvoicesInXero() {
        return newInvoicesInXero;
    }

    Optional<String> getRefreshTokenEncrypted() {
        return Optional.ofNullable(refreshTokenEncrypted);
    }
}
