package nz.co.fernwork.crm.messaging.mailbox;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.Clock;
import java.util.Optional;
import nz.co.fernwork.crm.shared.crypto.TokenCipher;
import nz.co.fernwork.crm.shared.mail.DeliveryException;
import nz.co.fernwork.crm.shared.mail.EmailSender.OutgoingEmail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends a member's email from the business mailbox over SMTP (docs/adr/0018). Without a mailbox, email goes out
 * from the platform address as before; with a mailbox that refused its password, nothing goes out. The caller
 * reads the route and the account in the tenant's transaction and sends outside it.
 */
@Service
public class MailboxSendService {

    /** The failure code of a message that met a mailbox needing a new password. */
    public static final String NEEDS_RECONNECT = "MAILBOX_NEEDS_RECONNECT";

    private static final Logger LOG = LoggerFactory.getLogger(MailboxSendService.class);

    private final MailboxConnectionRepository connectionRepository;
    private final MailServerClient mailServerClient;
    private final TokenCipher tokenCipher;
    private final Clock clock;

    MailboxSendService(
            MailboxConnectionRepository connectionRepository,
            MailServerClient mailServerClient,
            TokenCipher tokenCipher,
            Clock clock) {
        this.connectionRepository = connectionRepository;
        this.mailServerClient = mailServerClient;
        this.tokenCipher = tokenCipher;
        this.clock = clock;
    }

    /** How the tenant's email goes out. */
    public enum Route {
        /** No business mailbox: from the platform address (Postmark). */
        PLATFORM,
        MAILBOX,
        /** The mailbox refused its password: not sent until it is reconnected. */
        NEEDS_RECONNECT
    }

    /** Where to send from and how to sign in; the password is in memory only while the email is sent. */
    public record MailboxAccount(String address, MailServerSettings settings, Optional<String> sentCopyFolder) {

        @Override
        public String toString() {
            return "MailboxAccount[" + settings + "]";
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Route route() {
        return connectionRepository
                .findCurrent()
                .map(connection ->
                        connection.getStatus() == MailboxStatus.ACTIVE ? Route.MAILBOX : Route.NEEDS_RECONNECT)
                .orElse(Route.PLATFORM);
    }

    /** The working mailbox of the tenant, with its password decrypted. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<MailboxAccount> account() {
        return connectionRepository
                .findCurrent()
                .filter(connection -> connection.getStatus() == MailboxStatus.ACTIVE)
                .flatMap(connection -> connection
                        .getPasswordEncrypted()
                        .map(encrypted -> new MailboxAccount(
                                connection.getEmailAddress(),
                                connection.settings(tokenCipher.decrypt(encrypted)),
                                connection.getPreset().needsSentCopy()
                                        ? connection.getSentFolder()
                                        : Optional.empty())));
    }

    /**
     * Sends the email and returns its Message-ID. A refused password throws {@link #NEEDS_RECONNECT} (the caller
     * then marks the mailbox). Only a server that could not be reached is tried again: after a time-out or an
     * error later on the mail may already have gone out, and a second try would send it twice. Hosts that do not file
     * sent mail themselves get a copy in the Sent folder.
     */
    @Transactional(propagation = Propagation.NEVER)
    public String send(MailboxAccount account, OutgoingEmail email) {
        MimeMessage message = MimeMessageWriter.write(email, account.address(), clock.instant());
        try {
            mailServerClient.send(account.settings(), message);
        } catch (MailServerException e) {
            if (e.authentication()) {
                throw new DeliveryException(NEEDS_RECONNECT, false);
            }
            throw new DeliveryException("MAILBOX_" + e.code(), MailServerException.HOST_UNREACHABLE.equals(e.code()));
        }
        if (account.sentCopyFolder().isPresent()) {
            try {
                mailServerClient.appendToSent(
                        account.settings(), account.sentCopyFolder().get(), message);
            } catch (MailServerException e) {
                // The mail went out; only the copy in the mailbox is missing
                LOG.warn("Sent mail not copied to the Sent folder of the business mailbox (code {})", e.code());
            }
        }
        return email.threading().messageId().orElseGet(() -> messageId(message));
    }

    /** The mailbox refused its password while sending: syncing and sending stop until it is reconnected. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void markNeedsReconnect() {
        connectionRepository
                .findAndLockCurrent()
                .ifPresent(connection -> connection.markNeedsReconnect(MailServerException.AUTH_FAILED));
    }

    private static String messageId(MimeMessage message) {
        try {
            return message.getMessageID();
        } catch (MessagingException e) {
            throw new IllegalStateException("The email has no Message-ID", e);
        }
    }
}
