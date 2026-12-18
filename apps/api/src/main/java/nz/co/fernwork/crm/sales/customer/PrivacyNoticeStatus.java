package nz.co.fernwork.crm.sales.customer;

/** Whether the person has to be told that we hold their details (IPP3A, docs/domain-model.md). */
public enum PrivacyNoticeStatus {
    NOT_REQUIRED,
    PENDING,
    NOTIFIED
}
