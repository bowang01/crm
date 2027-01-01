package nz.co.fernwork.crm.tenancy.user;

import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.shared.mail.DeliveryException;
import nz.co.fernwork.crm.shared.mail.EmailSender;
import nz.co.fernwork.crm.shared.mail.EmailSender.OutgoingEmail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Sends a password reset email after the link was saved (docs/adr/0023), outside any transaction. A failed send is
 * only logged: the caller answers the same whatever happens, so nobody learns whether the email has an account.
 * Never logs the address or the text.
 */
@Component
public class PasswordResetMailer {

    private static final Logger LOG = LoggerFactory.getLogger(PasswordResetMailer.class);

    /** The sender's name; the reset is about the account, not about one business. */
    static final String SENDER_NAME = "CRM";

    private final EmailSender emailSender;
    private final String publicBaseUrl;

    PasswordResetMailer(EmailSender emailSender, @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.emailSender = emailSender;
        this.publicBaseUrl = publicBaseUrl.strip().replaceAll("/+$", "");
    }

    public void send(PasswordResetService.ResetLink link) {
        if (!emailSender.delivers()) {
            LOG.info("Password reset email not sent: no email provider is configured");
            return;
        }
        if (publicBaseUrl.isEmpty()) {
            LOG.warn("Password reset email not sent: crm.public-base-url is not set");
            return;
        }
        PasswordResetEmail text = PasswordResetEmail.of(link.name(), publicBaseUrl, link.token());
        try {
            emailSender.send(new OutgoingEmail(
                    SENDER_NAME,
                    link.email(),
                    Optional.empty(),
                    text.subject(),
                    text.body(),
                    List.of(),
                    EmailSender.Threading.NONE,
                    Optional.of(text.html()),
                    List.of()));
        } catch (DeliveryException e) {
            LOG.warn("Password reset email could not be sent: {}", e.code());
        } catch (RuntimeException e) {
            LOG.warn("Password reset email could not be sent: {}", e.getClass().getSimpleName());
        }
    }
}
