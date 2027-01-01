package nz.co.fernwork.crm.tenancy.member;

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
 * Sends an invitation email after the invitation was saved (docs/adr/0022-member-invitations.md), outside any
 * transaction. A failed send never undoes the invitation: the caller reports it, and the link can be copied or the
 * invitation resent. Never logs the address or the text.
 */
@Component
class InvitationMailer {

    private static final Logger LOG = LoggerFactory.getLogger(InvitationMailer.class);

    private final EmailSender emailSender;
    private final String publicBaseUrl;

    InvitationMailer(EmailSender emailSender, @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.emailSender = emailSender;
        this.publicBaseUrl = publicBaseUrl.strip().replaceAll("/+$", "");
    }

    /**
     * Whether the email was handed to a provider that delivers it; false without one (the local stand-in delivers
     * nothing), without a public address for the link, or when the provider refused it.
     */
    boolean send(MemberInvitationService.Invitation invitation) {
        if (!emailSender.delivers()) {
            LOG.info("Invitation email not sent: no email provider is configured");
            return false;
        }
        if (publicBaseUrl.isEmpty()) {
            LOG.warn("Invitation email not sent: crm.public-base-url is not set");
            return false;
        }
        InvitationEmail text = InvitationEmail.of(
                invitation.personName(),
                invitation.businessName(),
                invitation.inviterName(),
                publicBaseUrl,
                invitation.setupToken());
        try {
            emailSender.send(new OutgoingEmail(
                    invitation.businessName(),
                    invitation.email(),
                    Optional.empty(),
                    text.subject(),
                    text.body(),
                    List.of(),
                    EmailSender.Threading.NONE,
                    Optional.of(text.html()),
                    List.of()));
            return true;
        } catch (DeliveryException e) {
            // The code is short and holds nothing of the address or the text
            LOG.warn("Invitation email could not be sent: {}", e.code());
            return false;
        } catch (RuntimeException e) {
            LOG.warn("Invitation email could not be sent: {}", e.getClass().getSimpleName());
            return false;
        }
    }
}
