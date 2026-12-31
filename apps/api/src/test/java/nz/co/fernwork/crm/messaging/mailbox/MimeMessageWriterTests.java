package nz.co.fernwork.crm.messaging.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.mail.Multipart;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.shared.mail.EmailSender.Attachment;
import nz.co.fernwork.crm.shared.mail.EmailSender.InlinePart;
import nz.co.fernwork.crm.shared.mail.EmailSender.OutgoingEmail;
import nz.co.fernwork.crm.shared.mail.EmailSender.Threading;
import org.junit.jupiter.api.Test;

class MimeMessageWriterTests {

    private static final Instant NOW = Instant.parse("2026-12-29T09:00:00Z");

    private static OutgoingEmail email(List<Attachment> attachments, Threading threading) {
        return new OutgoingEmail(
                "Aroha Ngata", "kim@example.com", Optional.empty(), "Your quote", "Kia ora", attachments, threading);
    }

    @Test
    void itIsFromTheMailboxWithTheMembersNameAndKeepsTheCrmsMessageId() throws Exception {
        MimeMessage message = MimeMessageWriter.write(
                email(List.of(), new Threading(Optional.of("<a1@acme.co.nz>"), Optional.empty(), List.of())),
                "info@acme.co.nz",
                NOW);

        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertThat(from.getAddress()).isEqualTo("info@acme.co.nz");
        assertThat(from.getPersonal()).isEqualTo("Aroha Ngata");
        assertThat(message.getMessageID()).isEqualTo("<a1@acme.co.nz>");
        assertThat(message.getReplyTo()[0].toString()).isEqualTo(from.toString());
        assertThat(message.getContent()).isEqualTo("Kia ora");
    }

    @Test
    void aReplyNamesWhatItAnswers() throws Exception {
        MimeMessage message = MimeMessageWriter.write(
                email(
                        List.of(),
                        new Threading(
                                Optional.of("<a3@acme.co.nz>"),
                                Optional.of("<a2@example.com>"),
                                List.of("<a1@acme.co.nz>", "<a2@example.com>"))),
                "info@acme.co.nz",
                NOW);

        assertThat(message.getHeader("In-Reply-To")).containsExactly("<a2@example.com>");
        assertThat(message.getHeader("References")).containsExactly("<a1@acme.co.nz> <a2@example.com>");
    }

    @Test
    void attachmentsGoInAMixedMessageAfterTheText() throws Exception {
        MimeMessage message = MimeMessageWriter.write(
                email(
                        List.of(new Attachment("Quote Q-7.pdf", "application/pdf", new byte[] {1, 2, 3})),
                        Threading.NONE),
                "info@acme.co.nz",
                NOW);

        Multipart mixed = (Multipart) message.getContent();
        assertThat(mixed.getContentType()).startsWith("multipart/mixed");
        assertThat(mixed.getCount()).isEqualTo(2);
        assertThat(mixed.getBodyPart(0).getContent()).isEqualTo("Kia ora");
        assertThat(mixed.getBodyPart(1).getFileName()).isEqualTo("Quote Q-7.pdf");
    }

    @Test
    void htmlGoesNextToTheTextWithItsPicturesInline() throws Exception {
        OutgoingEmail email = new OutgoingEmail(
                "Aroha Ngata",
                "kim@example.com",
                Optional.empty(),
                "Your quote",
                "Kia ora",
                List.of(new Attachment("Quote Q-7.pdf", "application/pdf", new byte[] {1})),
                Threading.NONE,
                Optional.of("<p>Kia ora</p><img src=\"cid:signature-1\">"),
                List.of(new InlinePart("signature-1", "image/png", new byte[] {2})));

        MimeMessage message = MimeMessageWriter.write(email, "info@acme.co.nz", NOW);

        Multipart mixed = (Multipart) message.getContent();
        Multipart alternative = (Multipart) mixed.getBodyPart(0).getContent();
        assertThat(alternative.getContentType()).startsWith("multipart/alternative");
        assertThat(alternative.getBodyPart(0).getContent()).isEqualTo("Kia ora");
        Multipart related = (Multipart) alternative.getBodyPart(1).getContent();
        assertThat(related.getContentType()).startsWith("multipart/related");
        assertThat(related.getBodyPart(0).isMimeType("text/html")).isTrue();
        MimeBodyPart picture = (MimeBodyPart) related.getBodyPart(1);
        assertThat(picture.getContentID()).isEqualTo("<signature-1>");
        assertThat(picture.getDisposition()).isEqualTo(MimeBodyPart.INLINE);
        assertThat(mixed.getBodyPart(1).getFileName()).isEqualTo("Quote Q-7.pdf");
    }
}
