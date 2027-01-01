package nz.co.fernwork.crm.tenancy.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * A one-time link for a user (table user_tokens, docs/adr/0017). Only the SHA-256 of the token is stored, so the
 * table does not give anybody a working link. A platform table: no tenant_id, reached only through users.
 */
@Entity
@Table(name = "user_tokens")
class UserToken {

    /** How long a set-up link works. */
    static final Duration ACCOUNT_SETUP_VALID_FOR = Duration.ofDays(7);

    /** How long a password reset link works (docs/adr/0023). */
    static final Duration PASSWORD_RESET_VALID_FOR = Duration.ofHours(1);

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, length = 30, updatable = false)
    private UserTokenPurpose purpose;

    @Column(name = "token_hash", nullable = false, length = 128, updatable = false)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected UserToken() {}

    private UserToken(UUID userId, UserTokenPurpose purpose, String token, Instant now, Duration validFor) {
        this.userId = userId;
        this.purpose = purpose;
        this.tokenHash = hash(token);
        this.expiresAt = now.plus(validFor);
        this.createdAt = now;
    }

    /** The set-up link of a new admin, for the token the caller made (and shows once). */
    static UserToken accountSetup(UUID userId, String token, Instant now) {
        return new UserToken(userId, UserTokenPurpose.ACCOUNT_SETUP, token, now, ACCOUNT_SETUP_VALID_FOR);
    }

    /** A password reset link (docs/adr/0023), for the token the caller made and emails. */
    static UserToken passwordReset(UUID userId, String token, Instant now) {
        return new UserToken(userId, UserTokenPurpose.RESET_PASSWORD, token, now, PASSWORD_RESET_VALID_FOR);
    }

    /** Whether the link still works: not used or replaced, and not expired. */
    boolean usable(Instant now) {
        return usedAt == null && now.isBefore(expiresAt);
    }

    /** The link was used, or a newer one replaces it; either way it never works again. */
    void end(Instant now) {
        if (usedAt == null) {
            usedAt = now;
        }
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    UUID getUserId() {
        return userId;
    }

    UserTokenPurpose getPurpose() {
        return purpose;
    }

    /** What is stored for a token and looked up again: SHA-256, hex. */
    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing", e);
        }
    }
}
