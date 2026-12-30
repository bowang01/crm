package nz.co.fernwork.crm.calendar.provider;

import java.util.OptionalInt;

/** A calendar service did not do what was asked. The code is stored and shown; it never holds a message of the service. */
public class CalendarException extends RuntimeException {

    /** The token was refused: the member has to connect again. */
    public static final String AUTH = "AUTH";
    /** The service refused the request itself, trying again cannot help. */
    public static final String REJECTED = "REJECTED";
    /** The service or the network did not answer; trying again may help. */
    public static final String UNAVAILABLE = "UNAVAILABLE";
    /** The member signed in but left access to the calendar out at consent: the connection is not saved. */
    public static final String SCOPE_MISSING = "SCOPE_MISSING";

    private final String code;
    private final boolean retryable;
    private final int httpStatus;

    public CalendarException(String code, boolean retryable) {
        this(code, retryable, 0);
    }

    /** With the HTTP status the service answered, for the log: it tells why, and holds no personal data. */
    public CalendarException(String code, boolean retryable, int httpStatus) {
        super(code);
        this.code = code;
        this.retryable = retryable;
        this.httpStatus = httpStatus;
    }

    /** The HTTP status the service answered; empty when there was no answer (a timeout, no network). */
    public OptionalInt httpStatus() {
        return httpStatus > 0 ? OptionalInt.of(httpStatus) : OptionalInt.empty();
    }

    /** "REJECTED (HTTP 403)", or the code alone: what a log line says about the failure. */
    public String describe() {
        return httpStatus > 0 ? code + " (HTTP " + httpStatus + ")" : code;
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
