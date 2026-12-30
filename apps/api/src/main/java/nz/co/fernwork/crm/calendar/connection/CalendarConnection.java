package nz.co.fernwork.crm.calendar.connection;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.calendar.provider.CalendarProvider;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * A member's connection to their Microsoft 365 calendar (docs/adr/0009). Only that member can see or use it.
 * The tokens are stored encrypted; a disconnected row keeps no token.
 */
@Entity
@Table(name = "calendar_connections")
class CalendarConnection extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, updatable = false, length = 30)
    private CalendarProvider provider;

    @Column(name = "account_email", length = 256)
    private String accountEmail;

    @Column(name = "refresh_token_encrypted")
    private String refreshTokenEncrypted;

    @Column(name = "access_token_encrypted")
    private String accessTokenEncrypted;

    @Column(name = "access_token_expires_at")
    private Instant accessTokenExpiresAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ConnectionStatus status;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    /** Google's sync token for reading changes back (docs/adr/0020). Not a credential: useless without a token. */
    @Column(name = "sync_token")
    private String syncToken;

    @Column(name = "pulled_at")
    private Instant pulledAt;

    protected CalendarConnection() {}

    static CalendarConnection connect(
            UUID userId,
            CalendarProvider provider,
            Optional<String> accountEmail,
            String refreshTokenEncrypted,
            String accessTokenEncrypted,
            Instant accessTokenExpiresAt,
            Instant now) {
        CalendarConnection connection = new CalendarConnection();
        connection.userId = userId;
        connection.provider = provider;
        connection.reconnect(accountEmail, refreshTokenEncrypted, accessTokenEncrypted, accessTokenExpiresAt, now);
        return connection;
    }

    /** The member consented again: new tokens, working again. */
    void reconnect(
            Optional<String> accountEmail,
            String refreshTokenEncrypted,
            String accessTokenEncrypted,
            Instant accessTokenExpiresAt,
            Instant now) {
        this.accountEmail = accountEmail.orElse(this.accountEmail);
        this.refreshTokenEncrypted = refreshTokenEncrypted;
        this.accessTokenEncrypted = accessTokenEncrypted;
        this.accessTokenExpiresAt = accessTokenExpiresAt;
        this.status = ConnectionStatus.ACTIVE;
        this.connectedAt = now;
        // The account may be another one: its changes are listed from the start
        this.syncToken = null;
    }

    /**
     * Changes were read back up to this token. A token is only kept for the connection it was read for: when the
     * row was reconnected in the meantime, the given token belongs to the old one and is dropped.
     */
    void storeSyncToken(String token, Instant readSince, Instant now) {
        if (connectedAt.isAfter(readSince)) {
            return;
        }
        this.syncToken = token;
        this.pulledAt = now;
    }

    /** The calendar refused the token: the next read lists everything again. */
    void clearSyncToken() {
        syncToken = null;
    }

    Optional<String> getSyncToken() {
        return Optional.ofNullable(syncToken);
    }

    /** New tokens from a refresh. The service may keep the old refresh token, then none is given. */
    void storeTokens(Optional<String> refreshTokenEncrypted, String accessTokenEncrypted, Instant expiresAt) {
        refreshTokenEncrypted.ifPresent(token -> this.refreshTokenEncrypted = token);
        this.accessTokenEncrypted = accessTokenEncrypted;
        this.accessTokenExpiresAt = expiresAt;
    }

    /** The service refused the access token: it is forgotten and the next use refreshes it. */
    void forgetAccessToken() {
        accessTokenEncrypted = null;
        accessTokenExpiresAt = null;
    }

    /** The service refused the refresh token; nothing is sent until the member connects again. */
    void markNeedsReconnect() {
        status = ConnectionStatus.NEEDS_RECONNECT;
        accessTokenEncrypted = null;
        accessTokenExpiresAt = null;
    }

    /** Clears every token and hides the row. */
    void disconnect(Instant now) {
        refreshTokenEncrypted = null;
        accessTokenEncrypted = null;
        accessTokenExpiresAt = null;
        syncToken = null;
        markDeleted(now);
    }

    /** The access token if it is still good for at least the margin. */
    Optional<String> usableAccessToken(Instant now, long marginSeconds) {
        if (accessTokenEncrypted == null
                || accessTokenExpiresAt == null
                || !accessTokenExpiresAt.isAfter(now.plusSeconds(marginSeconds))) {
            return Optional.empty();
        }
        return Optional.of(accessTokenEncrypted);
    }

    CalendarProvider getProvider() {
        return provider;
    }

    UUID getUserId() {
        return userId;
    }

    ConnectionStatus getStatus() {
        return status;
    }

    Optional<String> getAccountEmail() {
        return Optional.ofNullable(accountEmail);
    }

    Optional<String> getRefreshTokenEncrypted() {
        return Optional.ofNullable(refreshTokenEncrypted);
    }
}
