package nz.co.fernwork.crm.shared.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.FilterDef;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/**
 * The common columns of every business table (docs/database-schema.md). Hibernate fills tenant_id
 * from the current tenant and adds it to every query; the soft-delete filter hides deleted rows,
 * also when an entity is loaded by id.
 */
@MappedSuperclass
@EntityListeners(BaseEntityListener.class)
@FilterDef(
        name = BaseEntity.SOFT_DELETE_FILTER,
        defaultCondition = "deleted_at is null",
        autoEnabled = true,
        applyToLoadByKey = true)
@Filter(name = BaseEntity.SOFT_DELETE_FILTER)
public abstract class BaseEntity {

    /** Switched off only in the reviewed exceptions of docs/architecture.md. */
    public static final String SOFT_DELETE_FILTER = "softDelete";

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_by_id", updatable = false)
    private UUID createdById;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Optional<Instant> getDeletedAt() {
        return Optional.ofNullable(deletedAt);
    }

    public Optional<UUID> getCreatedById() {
        return Optional.ofNullable(createdById);
    }

    public int getVersion() {
        return version;
    }

    /**
     * Refuses a change that was based on an older version of the row (docs/api-conventions.md,
     * "Concurrent edits"). JPA checks the version again when the change is written.
     */
    public void checkVersion(int expected) {
        if (version != expected) {
            throw new CrmException(ErrorCode.CONCURRENCY_CONFLICT);
        }
    }

    /** Soft delete: the row stays and the filter hides it. Only the privacy purge removes rows. */
    protected void markDeleted(Instant now) {
        if (deletedAt == null) {
            deletedAt = now;
        }
    }

    void onCreate(Instant now, UUID createdBy) {
        createdAt = now;
        updatedAt = now;
        createdById = createdBy;
    }

    void onUpdate(Instant now) {
        updatedAt = now;
    }
}
