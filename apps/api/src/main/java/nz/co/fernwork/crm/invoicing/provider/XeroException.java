package nz.co.fernwork.crm.invoicing.provider;

import java.time.Duration;
import java.util.Optional;

/** Xero did not do what was asked. The code is stored and shown; it never holds a message of Xero. */
public class XeroException extends RuntimeException {

    /** The token was refused: the business has to connect again. */
    public static final String AUTH = "AUTH";
    /** Xero refused the request itself, trying again cannot help. */
    public static final String REJECTED = "REJECTED";
    /** Xero or the network did not answer; trying again may help. */
    public static final String UNAVAILABLE = "UNAVAILABLE";
    /** Too many calls for the organisation (429): Xero says how long to wait in {@link #retryAfter()}. */
    public static final String RATE_LIMITED = "RATE_LIMITED";

    private final String code;
    private final boolean retryable;
    private final Duration retryAfter;

    public XeroException(String code, boolean retryable) {
        this(code, retryable, Optional.empty());
    }

    private XeroException(String code, boolean retryable, Optional<Duration> retryAfter) {
        super(code);
        this.code = code;
        this.retryable = retryable;
        this.retryAfter = retryAfter.orElse(null);
    }

    /** Xero refused the call for the rate limit; wait is its Retry-After, when it gave one. */
    public static XeroException rateLimited(Optional<Duration> wait) {
        return new XeroException(RATE_LIMITED, true, wait);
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

    public boolean rateLimited() {
        return RATE_LIMITED.equals(code);
    }

    /** How long Xero asked to wait; empty unless it was rate limited and said so. */
    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
