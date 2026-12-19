package nz.co.fernwork.crm.shared.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** One append-only entry of the audit log. Never updated or deleted. */
@Entity
@Table(name = "audit_logs")
class AuditLog {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, updatable = false, length = 60)
    private AuditAction action;

    @Column(name = "entity_type", updatable = false, length = 30)
    private String entityType;

    @Column(name = "entity_id", updatable = false)
    private UUID entityId;

    /** Names of changed fields, never personal values. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details", updatable = false)
    private String details;

    @JdbcTypeCode(SqlTypes.INET)
    @Column(name = "ip_address", updatable = false)
    private InetAddress ipAddress;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected AuditLog() {}

    AuditLog(UUID userId, AuditAction action, InetAddress ipAddress, Instant occurredAt) {
        this.userId = userId;
        this.action = action;
        this.ipAddress = ipAddress;
        this.occurredAt = occurredAt;
    }

    /** An action on one record with the names of what it touched (never values), e.g. correcting a person. */
    AuditLog(UUID userId, AuditAction action, String entityType, UUID entityId, String details, Instant occurredAt) {
        this(userId, action, entityType, entityId, occurredAt);
        this.details = details;
    }

    /** An action on one record, e.g. deleting a customer. */
    AuditLog(UUID userId, AuditAction action, String entityType, UUID entityId, Instant occurredAt) {
        this.userId = userId;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.occurredAt = occurredAt;
    }
}
