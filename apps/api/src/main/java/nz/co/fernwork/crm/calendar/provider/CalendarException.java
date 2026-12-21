package nz.co.fernwork.crm.calendar.provider;

/** A calendar service did not do what was asked. The code is stored and shown; it never holds a message of the service. */
public class CalendarException extends RuntimeException {

    /** The token was refused: the member has to connect again. */
    public static final String AUTH = "AUTH";
    /** The service refused the request itself, trying again cannot help. */
    public static final String REJECTED = "REJECTED";
    /** The service or the network did not answer; trying again may help. */
    public static final String UNAVAILABLE = "UNAVAILABLE";

    private final String code;
    private final boolean retryable;

    public CalendarException(String code, boolean retryable) {
        super(code);
        this.code = code;
        this.retryable = retryable;
    }

    public String code() {
        return code;
    }

    public boolean retryable() {
        return retryable;
    }

    public boolean authFailed() {
        return AUTH.equals(code);
    }
}
