package nz.co.fernwork.crm.shared.audit;

/** Security-relevant actions (audit_logs.action). */
public enum AuditAction {
    /** Written when the user enters a tenant. */
    LOGIN,
    EXPORT,
    DELETE,
    PERMISSION_CHANGE,
    PURGE,
    STAGE_CORRECTION
}
