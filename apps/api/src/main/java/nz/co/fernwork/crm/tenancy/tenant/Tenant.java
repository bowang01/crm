package nz.co.fernwork.crm.tenancy.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** A customer business. A platform table: it has no tenant_id and is not filtered by tenant. */
@Entity
@Table(name = "tenants")
public class Tenant {

    static final String DEFAULT_PLAN = "STANDARD";

    /** Assigned before saving, so the tenant's own rows can be written in the same transaction. */
    @Id
    private UUID id;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "plan", nullable = false, length = 30)
    private String plan;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private TenantStatus status;

    @Column(name = "time_zone", nullable = false, length = 60)
    private String timeZone;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "locale", nullable = false, length = 10)
    private String locale;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** A wrapper type, so Spring Data sees a new tenant by its null version. */
    @Version
    @Column(name = "version", nullable = false)
    private Integer version;

    protected Tenant() {}

    Tenant(UUID id, String name, Instant now) {
        this.id = id;
        this.name = name;
        this.plan = DEFAULT_PLAN;
        this.status = TenantStatus.TRIAL;
        this.timeZone = "Pacific/Auckland";
        this.currency = "NZD";
        this.locale = "en-NZ";
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** The business name; the caller checks it. Only TenantProfileService calls it. */
    public void rename(String newName, Instant now) {
        name = newName;
        updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public TenantStatus getStatus() {
        return status;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public String getCurrency() {
        return currency;
    }
}
