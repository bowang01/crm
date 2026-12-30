package nz.co.fernwork.crm.messaging.mailbox;

import jakarta.activation.DataHandler;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.util.ByteArrayDataSource;
import java.io.UnsupportedEncodingException;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.Properties;
import nz.co.fernwork.crm.shared.mail.EmailSender.Attachment;
import nz.co.fernwork.crm.shared.mail.EmailSender.InlinePart;
import nz.co.fernwork.crm.shared.mail.EmailSender.OutgoingEmail;

/**
 * Builds the MIME message the business mailbox sends (docs/adr/0018): From is the mailbox with the member's name,
 * the Message-ID is the CRM's own (so the copy in the Sent folder and the replies can be matched), and a reply
 * carries In-Reply-To and References.
 */
final class MimeMessageWriter {

    private static final Session SESSION = Session.getInstance(new Properties());

    private MimeMessageWriter() {}

    static MimeMessage write(OutgoingEmail email, String fromAddress, Instant now) {
        try {
            MimeMessage message = new FixedIdMimeMessage(email.threading().messageId());
            message.setFrom(new InternetAddress(fromAddress, email.fromName(), "UTF-8"));
            message.setRecipients(MimeMessage.RecipientType.TO, InternetAddress.parse(email.to(), true));
            if (email.replyTo().isPresent() && !email.replyTo().get().equalsIgnoreCase(fromAddress)) {
                message.setReplyTo(InternetAddress.parse(email.replyTo().get(), true));
            }
            message.setSubject(email.subject(), "UTF-8");
            message.setSentDate(Date.from(now));
            email.threading().inReplyTo().ifPresent(id -> header(message, "In-Reply-To", id));
            if (!email.threading().references().isEmpty()) {
                header(message, "References", String.join(" ", email.threading().references()));
            }
            // text, or alternative(text, html or related(html, pictures)); in mixed with the attachments
            if (email.attachments().isEmpty()) {
                if (email.html().isEmpty()) {
                    message.setText(email.body(), "UTF-8");
                } else {
                    message.setContent(alternative(email));
                }
            } else {
                MimeMultipart mixed = new MimeMultipart("mixed");
                MimeBodyPart content = new MimeBodyPart();
                if (email.html().isEmpty()) {
                    content.setText(email.body(), "UTF-8");
                } else {
                    content.setContent(alternative(email));
                }
                mixed.addBodyPart(content);
                for (Attachment attachment : email.attachments()) {
                    mixed.addBodyPart(attachment(attachment));
                }
                message.setContent(mixed);
            }
            message.saveChanges();
            return message;
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new IllegalStateException("The email could not be built", e);
        }
    }

    private static MimeMultipart alternative(OutgoingEmail email) throws MessagingException {
        MimeMultipart alternative = new MimeMultipart("alternative");
        MimeBodyPart text = new MimeBodyPart();
        text.setText(email.body(), "UTF-8");
        alternative.addBodyPart(text);
        MimeBodyPart html = new MimeBodyPart();
        html.setText(email.html().orElseThrow(), "UTF-8", "html");
        if (email.inline().isEmpty()) {
            alternative.addBodyPart(html);
            return alternative;
        }
        MimeMultipart related = new MimeMultipart("related");
        related.addBodyPart(html);
        for (InlinePart picture : email.inline()) {
            MimeBodyPart part = new MimeBodyPart();
            part.setDataHandler(new DataHandler(new ByteArrayDataSource(picture.content(), picture.contentType())));
            part.setContentID("<" + picture.contentId() + ">");
            part.setDisposition(MimeBodyPart.INLINE);
            related.addBodyPart(part);
        }
        MimeBodyPart relatedPart = new MimeBodyPart();
        relatedPart.setContent(related);
        alternative.addBodyPart(relatedPart);
        return alternative;
    }

    private static MimeBodyPart attachment(Attachment attachment)
            throws MessagingException, UnsupportedEncodingException {
        MimeBodyPart part = new MimeBodyPart();
        part.setDataHandler(new DataHandler(new ByteArrayDataSource(attachment.content(), attachment.contentType())));
        part.setFileName(MimeUtility.encodeText(attachment.name(), "UTF-8", null));
        part.setDisposition(MimeBodyPart.ATTACHMENT);
        return part;
    }

    private static void header(MimeMessage message, String name, String value) {
        try {
            message.setHeader(name, value);
        } catch (MessagingException e) {
            throw new IllegalStateException("The email could not be built", e);
        }
    }

    /** Keeps the CRM's Message-ID: saveChanges would otherwise make a new one. */
    private static final class FixedIdMimeMessage extends MimeMessage {

        private final Optional<String> messageId;

        FixedIdMimeMessage(Optional<String> messageId) {
            super(SESSION);
            this.messageId = messageId;
        }

        @Override
        protected void updateMessageID() throws MessagingException {
            if (messageId.isPresent()) {
                setHeader("Message-ID", messageId.get());
            } else {
                super.updateMessageID();
            }
        }
    }
}
