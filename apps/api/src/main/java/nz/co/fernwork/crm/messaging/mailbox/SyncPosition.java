package nz.co.fernwork.crm.messaging.mailbox;

/**
 * How far one folder of the business mailbox has been read (docs/adr/0018): its UIDVALIDITY and the highest UID
 * already read. No history is imported, and a folder the server renumbered is read on from its new end.
 */
record SyncPosition(long uidValidity, long lastUid) {

    /** The position of a folder that was just connected: everything there now counts as read. */
    static SyncPosition startAt(long uidValidity, long uidNext) {
        return new SyncPosition(uidValidity, Math.max(0, uidNext - 1));
    }

    /**
     * What to do with the folder as the server shows it now. Same UIDVALIDITY: read the UIDs after lastUid. A
     * different one: the old UIDs mean nothing, so skip to the new end and read nothing this time.
     */
    Plan plan(long currentUidValidity, long currentUidNext) {
        if (currentUidValidity != uidValidity) {
            return new Plan(false, startAt(currentUidValidity, currentUidNext));
        }
        return new Plan(true, this);
    }

    /** The position after the messages up to this UID were stored; never moves back. */
    SyncPosition readUpTo(long uid) {
        return uid > lastUid ? new SyncPosition(uidValidity, uid) : this;
    }

    /** Whether to read, and the position to keep when nothing is read. */
    record Plan(boolean read, SyncPosition position) {}
}
