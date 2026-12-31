package nz.co.fernwork.crm.shared.audit;

import java.net.InetAddress;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes the audit log of the current tenant. Joins the caller's transaction. */
@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    AuditLogService(AuditLogRepository auditLogRepository, Clock clock) {
        this.auditLogRepository = auditLogRepository;
        this.clock = clock;
    }

    /** A sign-in into the current tenant, with the address it came from. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordLogin(UUID userId, Optional<InetAddress> ipAddress) {
        auditLogRepository.save(new AuditLog(userId, AuditAction.LOGIN, ipAddress.orElse(null), clock.instant()));
    }

    /** A record deleted by the user; entityType is the table name, e.g. customers. No personal values. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDelete(UUID userId, String entityType, UUID entityId) {
        auditLogRepository.save(new AuditLog(userId, AuditAction.DELETE, entityType, entityId, clock.instant()));
    }

    /** The data of one person exported; entityType is the table name of the record the request is about. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordExport(UUID userId, String entityType, UUID entityId) {
        auditLogRepository.save(new AuditLog(userId, AuditAction.EXPORT, entityType, entityId, clock.instant()));
    }

    /** The data of one person physically deleted. The id stays in the log; the entry holds no personal values. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPurge(UUID userId, String entityType, UUID entityId) {
        auditLogRepository.save(new AuditLog(userId, AuditAction.PURGE, entityType, entityId, clock.instant()));
    }

    /**
     * The details of a person corrected. {@code fields} are names of fixed fields such as "email", never
     * values; they are not escaped, so they must come from the code.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordCorrection(UUID userId, String entityType, UUID entityId, List<String> fields) {
        String details = fields.stream()
                .map(field -> "\"" + field + "\"")
                .collect(Collectors.joining(",", "{\"fields\":[", "]}"));
        auditLogRepository.save(
                new AuditLog(userId, AuditAction.CORRECTION, entityType, entityId, details, clock.instant()));
    }

    /**
     * A role added or changed, or a member given another role; entityType is the table name (roles,
     * tenant_memberships). {@code fields} are names of fixed fields such as "permissions", never values; they are not
     * escaped, so they must come from the code.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPermissionChange(UUID userId, String entityType, UUID entityId, List<String> fields) {
        String details = fields.stream()
                .map(field -> "\"" + field + "\"")
                .collect(Collectors.joining(",", "{\"fields\":[", "]}"));
        auditLogRepository.save(
                new AuditLog(userId, AuditAction.PERMISSION_CHANGE, entityType, entityId, details, clock.instant()));
    }

    /** A CSV file imported: how many rows were added and how many failed. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordImport(UUID userId, UUID importJobId, int imported, int failed) {
        String details = "{\"imported\":" + imported + ",\"failed\":" + failed + "}";
        auditLogRepository.save(
                new AuditLog(userId, AuditAction.IMPORT, "import_jobs", importJobId, details, clock.instant()));
    }

    /** A lead stage corrected by the user (role switch "correct"). No personal values. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordStageCorrection(UUID userId, UUID leadId) {
        auditLogRepository.save(new AuditLog(userId, AuditAction.STAGE_CORRECTION, "leads", leadId, clock.instant()));
    }

    /** The checklist of a project signed off or opened again; entityType is the table name. No personal values. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordChecklist(UUID userId, boolean signed, UUID projectId) {
        auditLogRepository.save(new AuditLog(
                userId,
                signed ? AuditAction.CHECKLIST_SIGN : AuditAction.CHECKLIST_REOPEN,
                "projects",
                projectId,
                clock.instant()));
    }

    /** An invoice moved to another status in Xero. from and to are names of statuses, never typed text. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInvoiceStatus(UUID userId, UUID invoiceId, String from, String to) {
        String details = "{\"from\":\"" + from + "\",\"to\":\"" + to + "\"}";
        auditLogRepository.save(
                new AuditLog(userId, AuditAction.INVOICE_STATUS, "invoices", invoiceId, details, clock.instant()));
    }

    /** A payment on an invoice booked in Xero. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInvoicePayment(UUID userId, UUID invoiceId) {
        auditLogRepository.save(
                new AuditLog(userId, AuditAction.INVOICE_PAYMENT, "invoices", invoiceId, clock.instant()));
    }

    /** A payment recorded by mistake on an invoice made in the CRM taken back. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInvoicePaymentRemoved(UUID userId, UUID invoiceId) {
        auditLogRepository.save(
                new AuditLog(userId, AuditAction.INVOICE_PAYMENT_REMOVED, "invoices", invoiceId, clock.instant()));
    }

    /** An outside service linked (CONNECT) or unlinked (DISCONNECT); entityType is the table name. No tokens. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordConnection(UUID userId, boolean connected, String entityType, UUID entityId) {
        auditLogRepository.save(new AuditLog(
                userId,
                connected ? AuditAction.CONNECT : AuditAction.DISCONNECT,
                entityType,
                entityId,
                clock.instant()));
    }
}
