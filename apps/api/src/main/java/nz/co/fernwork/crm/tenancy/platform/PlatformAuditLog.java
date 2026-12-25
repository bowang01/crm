package nz.co.fernwork.crm.tenancy.platform;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.net.InetAddress;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.tenancy.tenant.TenantStatus;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * One action of a platform admin (table platform_audit_logs, docs/adr/0017). Not a business table of a tenant,
 * so no tenant_id: the reviewed exception of docs/architecture.md. Append-only: nothing changes a saved row.
 */
@Entity
@Table(name = "platform_audit_logs")
class PlatformAuditLog {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 60, updatable = false)
    private PlatformAuditAction action;

    @Column(name = "affected_tenant_id", updatable = false)
    private UUID affectedTenantId;

    @Column(name = "affected_user_id", updatable = false)
    private UUID affectedUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", length = 20, updatable = false)
    private TenantStatus newStatus;

    @JdbcTypeCode(SqlTypes.INET)
    @Column(name = "ip_address", updatable = false)
    private InetAddress ipAddress;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected PlatformAuditLog() {}

    PlatformAuditLog(
            Optional<UUID> userId,
            PlatformAuditAction action,
            About about,
            Optional<InetAddress> ipAddress,
            Instant occurredAt) {
        this.userId = userId.orElse(null);
        this.action = action;
        this.affectedTenantId = about.tenantId().orElse(null);
        this.affectedUserId = about.userId().orElse(null);
        this.newStatus = about.newStatus().orElse(null);
        this.ipAddress = ipAddress.orElse(null);
        this.occurredAt = occurredAt;
    }

    /** What an entry is about: the business, the user, and the status the business moved to. */
    record About(Optional<UUID> tenantId, Optional<UUID> userId, Optional<TenantStatus> newStatus) {

        static final About NOTHING = new About(Optional.empty(), Optional.empty(), Optional.empty());

        static About tenant(UUID tenantId) {
            return new About(Optional.of(tenantId), Optional.empty(), Optional.empty());
        }
    }
}
