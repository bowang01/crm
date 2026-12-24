package nz.co.fernwork.crm.shared.audit;

/** Security-relevant actions (audit_logs.action). */
public enum AuditAction {
    /** Written when the user enters a tenant. */
    LOGIN,
    /** The data of one person was exported (privacy request: access). */
    EXPORT,
    DELETE,
    PERMISSION_CHANGE,
    /** The data of one person was physically deleted (privacy request: purge). */
    PURGE,
    STAGE_CORRECTION,
    /** The details of one person were corrected in all records (privacy request: correction). */
    CORRECTION,
    /** A CSV file was imported. */
    IMPORT,
    /** A member or admin linked an outside service (Outlook, Xero). */
    CONNECT,
    /** An outside service was unlinked. */
    DISCONNECT,
    /** The customer signed off the checklist of a project. */
    CHECKLIST_SIGN,
    /** A signed checklist was opened again. */
    CHECKLIST_REOPEN,
    /** An invoice was approved, submitted, moved back, voided or deleted. */
    INVOICE_STATUS,
    /** A payment recorded by mistake on an invoice made in the CRM was removed. */
    INVOICE_PAYMENT_REMOVED,
    /** A payment was recorded, in Xero or in the CRM. */
    INVOICE_PAYMENT
}
