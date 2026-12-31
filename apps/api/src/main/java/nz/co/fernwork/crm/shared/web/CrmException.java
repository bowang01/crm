package nz.co.fernwork.crm.shared.web;

/** A failure with one of the API error codes. The message is for the logs and must hold no personal data. */
public class CrmException extends RuntimeException {

    private final ErrorCode code;

    public CrmException(ErrorCode code) {
        super(code.name());
        this.code = code;
    }

    public CrmException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
