package nz.co.fernwork.crm.activities.meeting;

/** Where a meeting stands with the Outlook calendar of its owner (docs/adr/0009). */
public enum CalendarSyncState {
    /** Not in Outlook, and nothing to do: the owner has no connection. */
    NONE,
    /** Created, changed, deleted or handed over: the sync job has to write it. */
    PENDING,
    /** The sync job is writing it now. */
    SYNCING,
    /** The event in Outlook is as the meeting. */
    SYNCED,
    /** Outlook refused it; the member can try again. */
    FAILED
}
