package nz.co.fernwork.crm.shared.mail;

/**
 * A provider did not accept a message. The code is short and holds no text of the message; retryable says
 * whether trying again later can work (provider or network trouble) or not (a refused address or number).
 */
public class DeliveryException extends RuntimeException {

    private final String code;
    private final boolean retryable;

    public DeliveryException(String code, boolean retryable) {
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
}
