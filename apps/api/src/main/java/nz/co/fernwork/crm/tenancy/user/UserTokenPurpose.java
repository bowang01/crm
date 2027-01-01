package nz.co.fernwork.crm.tenancy.user;

/** What a one-time link does (docs/adr/0017, 0022); email confirmation and password reset come later. */
enum UserTokenPurpose {
    /** The first password of a new admin or of an invited member. */
    ACCOUNT_SETUP
}
