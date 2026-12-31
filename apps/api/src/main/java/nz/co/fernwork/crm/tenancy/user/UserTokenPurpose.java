package nz.co.fernwork.crm.tenancy.user;

/** What a one-time link does (docs/adr/0017); email confirmation and password reset come later. */
enum UserTokenPurpose {
    /** The first password of a new admin. */
    ACCOUNT_SETUP
}
