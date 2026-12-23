package nz.co.fernwork.crm.pool.meta;

/** Whether the page access token of a connected Facebook Page works (docs/adr/0013-lead-ad-intake.md). */
public enum MetaPageStatus {
    ACTIVE,
    /** Meta refused the token: the business has to connect Facebook again. */
    NEEDS_RECONNECT
}
