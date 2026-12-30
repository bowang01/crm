package nz.co.fernwork.crm.messaging.mailbox;

import jakarta.mail.AuthenticationFailedException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import javax.net.ssl.SSLException;

/**
 * A mail server refused or could not be reached (docs/adr/0018). Carries only a short code, never the server's
 * text, which may echo the username.
 */
public class MailServerException extends RuntimeException {

    public static final String AUTH_FAILED = "AUTH_FAILED";
    public static final String HOST_UNREACHABLE = "HOST_UNREACHABLE";
    /** A server on the CRM's own network, an IP address or a port that is not a mail port (MailHostGuard). */
    public static final String HOST_NOT_ALLOWED = "HOST_NOT_ALLOWED";

    public static final String TLS_REQUIRED = "TLS_REQUIRED";
    public static final String TIMEOUT = "TIMEOUT";
    public static final String NO_INBOX = "NO_INBOX";
    public static final String SERVER_ERROR = "SERVER_ERROR";

    private final String code;

    public MailServerException(String code) {
        super(code, null, false, false);
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** The password was refused: the connection needs a new one, retrying will not help. */
    public boolean authentication() {
        return AUTH_FAILED.equals(code);
    }

    /** The code for what Jakarta Mail threw, looking through its causes. */
    static MailServerException of(Throwable thrown) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (cause instanceof MailServerException known) {
                return known;
            }
            if (cause instanceof AuthenticationFailedException) {
                return new MailServerException(AUTH_FAILED);
            }
            if (cause instanceof SocketTimeoutException) {
                return new MailServerException(TIMEOUT);
            }
            if (cause instanceof UnknownHostException
                    || cause instanceof ConnectException
                    || cause instanceof NoRouteToHostException) {
                return new MailServerException(HOST_UNREACHABLE);
            }
            if (cause instanceof SSLException) {
                return new MailServerException(TLS_REQUIRED);
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        String text = thrown.getMessage() == null ? "" : thrown.getMessage();
        // STARTTLS that the server does not offer, with starttls.required set
        if (text.contains("STARTTLS")) {
            return new MailServerException(TLS_REQUIRED);
        }
        return new MailServerException(SERVER_ERROR);
    }
}
