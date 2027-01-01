package nz.co.fernwork.crm.tenancy.user;

/** What a one-time link does (docs/adr/0017, 0022, 0023); email confirmation comes later. */
enum UserTokenPurpose {
    /** The first password of a new admin or of an invited member. */
    ACCOUNT_SETUP,
    /** A new password for a forgotten one (docs/adr/0023). */
    RESET_PASSWORD
}
