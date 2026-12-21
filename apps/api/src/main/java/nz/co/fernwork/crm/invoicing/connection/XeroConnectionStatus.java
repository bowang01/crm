package nz.co.fernwork.crm.invoicing.connection;

/** Whether the Xero connection of a business still works. */
public enum XeroConnectionStatus {
    ACTIVE,
    /** Xero refused the saved token: an admin has to connect again. */
    NEEDS_RECONNECT
}
