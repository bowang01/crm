package nz.co.fernwork.crm.sales.lead;

/** Why an open lead is on the home page follow-up list. */
public enum FollowUpReason {
    /** The expected close date has passed. */
    CLOSE_DATE_MISSED,
    /** The lead is still at the first stage. */
    WAITING
}
