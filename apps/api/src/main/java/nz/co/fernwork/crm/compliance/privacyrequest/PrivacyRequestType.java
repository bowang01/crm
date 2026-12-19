package nz.co.fernwork.crm.compliance.privacyrequest;

/** What the person asked for (privacy_requests.type). */
public enum PrivacyRequestType {
    /** To see the data held about them: an export. */
    ACCESS,
    /** To have wrong details corrected. */
    CORRECTION,
    /** To have all data about them deleted for good. */
    PURGE
}
