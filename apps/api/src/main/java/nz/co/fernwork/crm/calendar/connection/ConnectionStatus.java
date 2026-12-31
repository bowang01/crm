package nz.co.fernwork.crm.calendar.connection;

/** Whether a connection still works. */
public enum ConnectionStatus {
    ACTIVE,
    /** The service refused the stored token: the member has to connect again. */
    NEEDS_RECONNECT
}
