package nz.co.fernwork.crm.messaging.message;

/** Where a sent message is (docs/domain-model.md, "Email, SMS and the inbox"). */
public enum SentMessageStatus {
    QUEUED,
    SENT,
    DELIVERED,
    FAILED,
    BOUNCED
}
