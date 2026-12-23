package nz.co.fernwork.crm.pool.meta.provider;

/** Meta did not do what was asked. The code never holds a message of Meta, which can echo what was sent. */
public class MetaException extends RuntimeException {

    /** The token was refused or lost its permissions: the business has to connect again. */
    public static final String AUTH = "AUTH";
    /** Meta refused the request itself; trying again cannot help. */
    public static final String REJECTED = "REJECTED";
    /** Meta or the network did not answer, or asked to slow down; trying again may help. */
    public static final String UNAVAILABLE = "UNAVAILABLE";

    private final String code;

    public MetaException(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }

    public boolean authFailed() {
        return AUTH.equals(code);
    }

    public boolean retryable() {
        return UNAVAILABLE.equals(code);
    }

    /**
     * The kind of a Graph API error, from the HTTP status and the error code in its answer: 190 and 102 (token) and
     * 10 and 200-299 (permission) need a new connection; 4, 17, 32, 341 and 613 (limits) and server errors may pass.
     */
    public static String classify(int httpStatus, int graphCode) {
        if (graphCode == 190 || graphCode == 102 || graphCode == 10 || (graphCode >= 200 && graphCode <= 299)) {
            return AUTH;
        }
        if (graphCode == 4 || graphCode == 17 || graphCode == 32 || graphCode == 341 || graphCode == 613) {
            return UNAVAILABLE;
        }
        if (httpStatus == 401) {
            return AUTH;
        }
        if (httpStatus == 429 || httpStatus >= 500) {
            return UNAVAILABLE;
        }
        return REJECTED;
    }
}
