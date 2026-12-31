package nz.co.fernwork.crm.invoicing.connection;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Duration;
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

    /** How often every open invoice is asked about by id, for the changes Xero's modified time misses. */
    static final Duration FULL_SYNC_EVERY = Duration.ofDays(1);

    /** How long syncs may fail without a break before the members who manage settings are told. */
    static final Duration ALERT_AFTER = Duration.ofHours(3);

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

    // Sync state (docs/adr/0015)

    @Column(name = "sync_cursor")
    private Instant syncCursor;

    @Column(name = "last_full_sync_at")
    private Instant lastFullSyncAt;

    @Column(name = "last_sync_succeeded_at")
    private Instant lastSyncSucceededAt;

    @Column(name = "sync_failures", nullable = false)
    private int syncFailures;

    @Column(name = "sync_failing_since")
    private Instant syncFailingSince;

    @Column(name = "last_sync_error_code", length = 50)
    private String lastSyncErrorCode;

    @Column(name = "sync_paused_until")
    private Instant syncPausedUntil;

    @Column(name = "sync_alerted_at")
    private Instant syncAlertedAt;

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
        // Perhaps another organisation, and a fresh start: the next sync follows every open invoice by id
        this.syncCursor = null;
        this.lastFullSyncAt = null;
        clearSyncTrouble();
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

    /** Where the next incremental sync starts; empty: the next sync follows the open invoices by id. */
    Optional<Instant> getSyncCursor() {
        return Optional.ofNullable(syncCursor);
    }

    /** Whether the open invoices are to be asked about by id: without a cursor, and once a day. */
    boolean fullSyncDue(Instant now) {
        return syncCursor == null || lastFullSyncAt == null || !lastFullSyncAt.isAfter(now.minus(FULL_SYNC_EVERY));
    }

    /** Xero asked to wait until a moment that has not come yet. */
    boolean syncPaused(Instant now) {
        return syncPausedUntil != null && syncPausedUntil.isAfter(now);
    }

    /**
     * A sync that began at startedAt succeeded. The cursor moves to that start when the sync saw every change
     * since the old cursor (cursorMoves); fullPassDone records the daily pass by id. A sync that began earlier and
     * ends later never moves anything back.
     *
     * <p>Without a cursor (a new connection, a reconnect, an admin's full resync) only a sync that made a pass by
     * id sets the first one: an incremental sync that was already running must not undo the request. A sync that
     * began before the connection was made again worked for the old one and moves nothing.
     */
    void recordSyncSuccess(Instant startedAt, boolean cursorMoves, boolean fullPassDone) {
        boolean forThisConnection = !startedAt.isBefore(connectedAt);
        boolean cursorMayMove = syncCursor == null ? fullPassDone : startedAt.isAfter(syncCursor);
        if (forThisConnection && cursorMoves && cursorMayMove) {
            syncCursor = startedAt;
        }
        if (forThisConnection && fullPassDone && (lastFullSyncAt == null || startedAt.isAfter(lastFullSyncAt))) {
            lastFullSyncAt = startedAt;
        }
        if (lastSyncSucceededAt == null || startedAt.isAfter(lastSyncSucceededAt)) {
            lastSyncSucceededAt = startedAt;
        }
        clearSyncTrouble();
    }

    /**
     * A sync failed; the cursor stays, so the next one that succeeds fetches what this one missed. pausedUntil is
     * set when Xero asked to wait.
     *
     * @return whether the members who manage settings are to be told now: syncs have failed without a break for
     *     {@link #ALERT_AFTER}, or the connection needs reconnecting. Only once until a sync succeeds again.
     */
    boolean recordSyncFailure(String code, Instant now, Optional<Instant> pausedUntil) {
        syncFailures++;
        if (syncFailingSince == null) {
            syncFailingSince = now;
        }
        lastSyncErrorCode = code;
        pausedUntil.ifPresent(until -> syncPausedUntil = until);
        return alertDue(now);
    }

    /**
     * Whether the members who manage settings are to be told now, without a new failure: syncs paused by Xero
     * record nothing, yet a pause of most of a day must still be told. Only once until a sync succeeds again.
     */
    boolean alertDue(Instant now) {
        boolean alert = syncAlertedAt == null
                && syncFailingSince != null
                && (status == XeroConnectionStatus.NEEDS_RECONNECT
                        || !syncFailingSince.isAfter(now.minus(ALERT_AFTER)));
        if (alert) {
            syncAlertedAt = now;
        }
        return alert;
    }

    /** Since when syncs fail without a break; empty while syncing works. */
    Optional<Instant> getSyncFailingSince() {
        return Optional.ofNullable(syncFailingSince);
    }

    /** An admin asked for a full resync: the next sync follows every open invoice by id. */
    void requestFullSync() {
        syncCursor = null;
        lastFullSyncAt = null;
    }

    private void clearSyncTrouble() {
        syncFailures = 0;
        syncFailingSince = null;
        lastSyncErrorCode = null;
        syncPausedUntil = null;
        syncAlertedAt = null;
    }

    Optional<Instant> getLastSyncSucceededAt() {
        return Optional.ofNullable(lastSyncSucceededAt);
    }

    /** Why the last sync failed; empty while syncing works. */
    Optional<String> getLastSyncErrorCode() {
        return Optional.ofNullable(lastSyncErrorCode);
    }

    /** Whether the members who manage settings were told that syncing fails, and it still does. */
    boolean syncFailing() {
        return syncAlertedAt != null;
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
