package nz.co.fernwork.crm.tenancy.platform;

/** What a platform audit entry records (docs/adr/0017; the values are listed in the column comment). */
enum PlatformAuditAction {
    /** The first platform admin was made from the environment at start. */
    PLATFORM_ADMIN_CREATED,
    PLATFORM_LOGIN,
    TENANT_OPENED,
    TENANT_STATUS_CHANGED,
    SETUP_LINK_CREATED,
    /** A new admin chose their first password with a set-up link. */
    ACCOUNT_SET_UP,
    /** Somebody chose a new password with a reset link (docs/adr/0023). */
    PASSWORD_RESET
}
