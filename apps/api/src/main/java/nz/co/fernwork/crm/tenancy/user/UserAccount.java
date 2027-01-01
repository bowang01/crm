package nz.co.fernwork.crm.tenancy.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * A sign-in account, shared by all tenants (table users). A platform table: no tenant_id, so the
 * soft-delete condition is written in the queries.
 */
@Entity
@Table(name = "users")
public class UserAccount {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "email", nullable = false, length = 256)
    private String email;

    @Column(name = "email_confirmed", nullable = false)
    private boolean emailConfirmed;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "access_failed_count", nullable = false)
    private int accessFailedCount;

    @Column(name = "lockout_end")
    private Instant lockoutEnd;

    @Column(name = "display_name", nullable = false, length = 200)
    private String displayName;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** Opens and suspends businesses (docs/adr/0017); not a role of any tenant. */
    @Column(name = "platform_admin", nullable = false)
    private boolean platformAdmin;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    protected UserAccount() {}

    UserAccount(String email, String displayName, String passwordHash, Instant now) {
        this.email = email;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.active = true;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    Optional<String> getPasswordHash() {
        return Optional.ofNullable(passwordHash);
    }

    /** Whether the user has chosen a password; a new admin has not until they use their set-up link. */
    boolean hasPassword() {
        return passwordHash != null;
    }

    /**
     * The first password, chosen through a set-up link (docs/adr/0017). Only for a user without one: a set-up link
     * never replaces a password somebody already chose.
     */
    void setFirstPassword(String newPasswordHash, Instant now) {
        if (passwordHash != null) {
            throw new IllegalStateException("The user already has a password");
        }
        this.passwordHash = newPasswordHash;
        this.updatedAt = now;
    }

    /**
     * A new password through a reset link (docs/adr/0023); it replaces any earlier one, and the failed sign-ins and a
     * lockout are forgotten, since the person proved they receive the account's email.
     */
    void resetPassword(String newPasswordHash, Instant now) {
        this.passwordHash = newPasswordHash;
        this.accessFailedCount = 0;
        this.lockoutEnd = null;
        this.updatedAt = now;
    }

    boolean isPlatformAdmin() {
        return platformAdmin;
    }

    /** Makes the user a platform admin; the password stays as it is. */
    void grantPlatformAdmin(Instant now) {
        this.platformAdmin = true;
        this.updatedAt = now;
    }

    /** Active and not deleted: may sign in. */
    boolean canSignIn() {
        return active && deletedAt == null;
    }
}
