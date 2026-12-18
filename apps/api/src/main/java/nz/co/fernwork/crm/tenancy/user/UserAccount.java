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

    /** Active and not deleted: may sign in. */
    boolean canSignIn() {
        return active && deletedAt == null;
    }
}
