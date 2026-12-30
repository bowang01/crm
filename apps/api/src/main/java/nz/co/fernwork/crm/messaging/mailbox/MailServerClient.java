package nz.co.fernwork.crm.messaging.mailbox;

import jakarta.mail.FetchProfile;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.Transport;
import jakarta.mail.UIDFolder;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.springframework.stereotype.Component;

/**
 * The only code that talks to a business mailbox's servers (docs/adr/0018), over Jakarta Mail. Every connection
 * is encrypted (TLS or required STARTTLS, server identity checked) and gives up after 30 seconds. Failures come
 * out as {@link MailServerException} with a short code; the server's own text is never kept or logged.
 */
@Component
class MailServerClient {

    /** Connect, read and write time-out of every connection. */
    static final int TIMEOUT_MILLIS = 30_000;

    /** A message larger than this is read with its headers only. */
    static final long LARGEST_MESSAGE_BYTES = 30L * 1024 * 1024;

    private final MailHostGuard hostGuard;

    MailServerClient(MailHostGuard hostGuard) {
        this.hostGuard = hostGuard;
    }

    /** One message read from a folder: its UID and the raw RFC 822 bytes. */
    record RawMail(long uid, byte[] raw, boolean headersOnly) {}

    /**
     * The messages after a UID, the oldest first, and whether more were left for the next run. When the folder's
     * UIDVALIDITY changed, nothing is read and uidNext tells where the folder ends now.
     */
    record Batch(long uidValidity, long uidNext, List<RawMail> mails, boolean more) {}

    /**
     * Signs in to both servers and finds where INBOX and the Sent folder end now. Nothing is changed in the
     * mailbox.
     */
    MailServerProbe probe(MailServerSettings settings) {
        try (Store store = openStore(settings)) {
            IMAPFolder inbox = (IMAPFolder) store.getFolder("INBOX");
            if (!inbox.exists()) {
                throw new MailServerException(MailServerException.NO_INBOX);
            }
            SyncPosition inboxEnd = end(inbox);
            Optional<IMAPFolder> sent = findSent(store);
            Optional<SyncPosition> sentEnd = Optional.empty();
            if (sent.isPresent()) {
                sentEnd = Optional.of(end(sent.get()));
            }
            checkSmtp(settings);
            return new MailServerProbe(inboxEnd, sent.map(Folder::getFullName), sentEnd);
        } catch (MessagingException | RuntimeException e) {
            throw MailServerException.of(e);
        }
    }

    /**
     * Up to max messages with a UID above the position's, when the folder still has its UIDVALIDITY. The folder is
     * opened read-only, so reading does not mark anything as seen.
     */
    Batch fetchAfter(MailServerSettings settings, String folderName, SyncPosition position, int max) {
        long lastUid = position.lastUid();
        try (Store store = openStore(settings)) {
            IMAPFolder folder = (IMAPFolder) store.getFolder(folderName);
            folder.open(Folder.READ_ONLY);
            try {
                long uidValidity = folder.getUIDValidity();
                if (uidValidity != position.uidValidity()) {
                    return new Batch(uidValidity, folder.getUIDNext(), List.of(), false);
                }
                Message[] found = folder.getMessagesByUID(lastUid + 1, UIDFolder.MAXUID);
                FetchProfile profile = new FetchProfile();
                profile.add(UIDFolder.FetchProfileItem.UID);
                profile.add(FetchProfile.Item.SIZE);
                folder.fetch(found, profile);
                // "n:*" also returns the last message when n is past the end, so the UID is checked again
                List<Message> newer = new ArrayList<>(Arrays.stream(found)
                        .filter(message -> uid(folder, message) > lastUid)
                        .sorted(Comparator.comparingLong(message -> uid(folder, message)))
                        .toList());
                boolean more = newer.size() > max;
                List<RawMail> mails = new ArrayList<>();
                for (Message message : newer.subList(0, Math.min(max, newer.size()))) {
                    mails.add(read(folder, (MimeMessage) message));
                }
                return new Batch(uidValidity, folder.getUIDNext(), mails, more);
            } finally {
                folder.close(false);
            }
        } catch (MessagingException | IOException | RuntimeException e) {
            throw MailServerException.of(e);
        }
    }

    /** Sets \Seen on these messages, when the folder still has the same UIDVALIDITY. */
    void markSeen(MailServerSettings settings, String folderName, long uidValidity, List<Long> uids) {
        if (uids.isEmpty()) {
            return;
        }
        try (Store store = openStore(settings)) {
            IMAPFolder folder = (IMAPFolder) store.getFolder(folderName);
            folder.open(Folder.READ_WRITE);
            try {
                if (folder.getUIDValidity() != uidValidity) {
                    return;
                }
                Message[] messages = Arrays.stream(folder.getMessagesByUID(
                                uids.stream().mapToLong(Long::longValue).toArray()))
                        .filter(message -> message != null)
                        .toArray(Message[]::new);
                folder.setFlags(messages, new Flags(Flags.Flag.SEEN), true);
            } finally {
                folder.close(false);
            }
        } catch (MessagingException | RuntimeException e) {
            throw MailServerException.of(e);
        }
    }

    /** Hands the message to the SMTP server; its Message-ID and headers are already set. */
    void send(MailServerSettings settings, MimeMessage message) {
        Session session = Session.getInstance(smtpProperties(settings));
        try (Transport transport = session.getTransport("smtp")) {
            transport.connect(settings.smtpHost(), settings.smtpPort(), settings.username(), settings.password());
            transport.sendMessage(message, message.getAllRecipients());
        } catch (MessagingException | RuntimeException e) {
            throw MailServerException.of(e);
        }
    }

    /** Puts a copy of a sent message, marked seen, in the Sent folder (hosts that do not file it themselves). */
    void appendToSent(MailServerSettings settings, String sentFolder, MimeMessage message) {
        try (Store store = openStore(settings)) {
            Folder folder = store.getFolder(sentFolder);
            message.setFlag(Flags.Flag.SEEN, true);
            folder.appendMessages(new Message[] {message});
        } catch (MessagingException | RuntimeException e) {
            throw MailServerException.of(e);
        }
    }

    private Store openStore(MailServerSettings settings) throws MessagingException {
        Session session = Session.getInstance(imapProperties(settings));
        Store store = session.getStore("imap");
        store.connect(settings.imapHost(), settings.imapPort(), settings.username(), settings.password());
        return store;
    }

    private void checkSmtp(MailServerSettings settings) throws MessagingException {
        Session session = Session.getInstance(smtpProperties(settings));
        try (Transport transport = session.getTransport("smtp")) {
            transport.connect(settings.smtpHost(), settings.smtpPort(), settings.username(), settings.password());
        }
    }

    Properties imapProperties(MailServerSettings settings) {
        return properties("imap", settings.imapHost(), settings.imapSecurity());
    }

    Properties smtpProperties(MailServerSettings settings) {
        Properties props = properties("smtp", settings.smtpHost(), settings.smtpSecurity());
        props.setProperty("mail.smtp.auth", "true");
        return props;
    }

    private Properties properties(String protocol, String host, MailSecurity security) {
        String prefix = "mail." + protocol + ".";
        Properties props = new Properties();
        if (security == MailSecurity.TLS) {
            props.setProperty(prefix + "ssl.enable", "true");
        } else {
            props.setProperty(prefix + "starttls.enable", "true");
            props.setProperty(prefix + "starttls.required", "true");
        }
        // Every connection goes through the guard's sockets, never a plain one after a refusal
        props.put(prefix + "socketFactory", hostGuard.socketFactory());
        props.setProperty(prefix + "socketFactory.fallback", "false");
        if (hostGuard.trusted(host)) {
            // A configured local test server: its own certificate is trusted without checking its name
            props.setProperty(prefix + "ssl.trust", host);
            props.setProperty(prefix + "ssl.checkserveridentity", "false");
        } else {
            props.setProperty(prefix + "ssl.checkserveridentity", "true");
        }
        props.setProperty(prefix + "connectiontimeout", String.valueOf(TIMEOUT_MILLIS));
        props.setProperty(prefix + "timeout", String.valueOf(TIMEOUT_MILLIS));
        props.setProperty(prefix + "writetimeout", String.valueOf(TIMEOUT_MILLIS));
        return props;
    }

    /** The folder flagged \Sent (RFC 6154), the same on Gmail in every language. */
    private static Optional<IMAPFolder> findSent(Store store) throws MessagingException {
        for (Folder folder : store.getDefaultFolder().list("*")) {
            if (folder instanceof IMAPFolder imap
                    && Arrays.stream(imap.getAttributes()).anyMatch("\\Sent"::equalsIgnoreCase)) {
                return Optional.of(imap);
            }
        }
        return Optional.empty();
    }

    private static SyncPosition end(IMAPFolder folder) throws MessagingException {
        folder.open(Folder.READ_ONLY);
        try {
            return SyncPosition.startAt(folder.getUIDValidity(), folder.getUIDNext());
        } finally {
            folder.close(false);
        }
    }

    private static RawMail read(IMAPFolder folder, MimeMessage message) throws MessagingException, IOException {
        long uid = folder.getUID(message);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (message.getSize() > LARGEST_MESSAGE_BYTES) {
            var headers = message.getAllHeaderLines();
            while (headers.hasMoreElements()) {
                out.write((headers.nextElement() + "\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            out.write("\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            return new RawMail(uid, out.toByteArray(), true);
        }
        message.writeTo(out);
        return new RawMail(uid, out.toByteArray(), false);
    }

    private static long uid(IMAPFolder folder, Message message) {
        try {
            return folder.getUID(message);
        } catch (MessagingException e) {
            throw MailServerException.of(e);
        }
    }
}
