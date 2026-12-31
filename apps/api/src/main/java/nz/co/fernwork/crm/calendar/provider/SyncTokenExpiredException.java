package nz.co.fernwork.crm.calendar.provider;

/** The calendar no longer accepts the stored sync token (Google answers 410): list again without one. */
public class SyncTokenExpiredException extends RuntimeException {

    public SyncTokenExpiredException() {
        super("SYNC_TOKEN_EXPIRED", null, false, false);
    }
}
