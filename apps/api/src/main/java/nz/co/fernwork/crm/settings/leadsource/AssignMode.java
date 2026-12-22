package nz.co.fernwork.crm.settings.leadsource;

/** How the pool enquiries of a website or platform source are assigned. */
public enum AssignMode {
    /** They wait in the pool for a member to claim. */
    MANUAL,
    /** Each one becomes a lead of the chosen member at once, unless the member is inactive or paused. */
    AUTO
}
