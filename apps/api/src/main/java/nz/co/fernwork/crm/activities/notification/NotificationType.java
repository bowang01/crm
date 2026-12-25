package nz.co.fernwork.crm.activities.notification;

/** What happened; the UI builds the text from it (docs/database-schema.md, "notifications"). */
public enum NotificationType {
    TASK_DUE,
    RECORD_ASSIGNED,
    MENTION,
    QUOTE_ACCEPTED,
    QUOTE_DECLINED,
    INVOICE_OVERDUE,
    INVOICE_PAID,
    REPLY_RECEIVED,
    REVIEW_RECEIVED,
    /** About no record: invoices are no longer updated from Xero (docs/adr/0015). */
    XERO_SYNC_FAILING
}
