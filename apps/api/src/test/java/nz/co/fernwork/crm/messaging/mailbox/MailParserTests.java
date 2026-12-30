package nz.co.fernwork.crm.messaging.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import nz.co.fernwork.crm.messaging.spi.FetchedMail;
import org.junit.jupiter.api.Test;

class MailParserTests {

    private static FetchedMail parse(String raw) {
        return MailParser.parse(42, raw.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8), false);
    }

    @Test
    void aPlainMailGivesItsSenderRecipientsTextAndThreadHeaders() {
        FetchedMail mail = parse("""
                From: =?UTF-8?Q?M=C4=81ui_Tane?= <Maui@Example.com>
                To: info@acme.co.nz, "Bo" <bo@acme.co.nz>
                Cc: kim@example.com
                Subject: Re: Heat pump
                Message-ID: <m2@example.com>
                In-Reply-To: <m1@acme.co.nz>
                References: <m0@acme.co.nz> <m1@acme.co.nz>
                Date: Tue, 29 Dec 2026 10:00:00 +1300
                Content-Type: text/plain; charset=UTF-8

                Yes please, Tuesday works.
                """);

        assertThat(mail.uid()).isEqualTo(42);
        assertThat(mail.fromEmail()).contains("maui@example.com");
        assertThat(mail.fromName()).contains("Māui Tane");
        assertThat(mail.to()).containsExactly("info@acme.co.nz", "bo@acme.co.nz");
        assertThat(mail.cc()).containsExactly("kim@example.com");
        assertThat(mail.subject()).contains("Re: Heat pump");
        assertThat(mail.text()).isEqualTo("Yes please, Tuesday works.");
        assertThat(mail.messageId()).contains("<m2@example.com>");
        assertThat(mail.inReplyTo()).isEqualTo("<m1@acme.co.nz>");
        assertThat(mail.date()).contains(Instant.parse("2026-12-28T21:00:00Z"));
        assertThat(mail.bounce()).isEmpty();
        assertThat(mail.spam() || mail.automatic() || mail.bulk()).isFalse();
    }

    @Test
    void anHtmlMailKeepsItsHtmlAndReadsItsFiles() {
        FetchedMail mail = parse("""
                From: kim@example.com
                To: info@acme.co.nz
                Subject: Photos
                Content-Type: multipart/mixed; boundary="b1"

                --b1
                Content-Type: text/html; charset=UTF-8

                <p>Hi there</p><p>See <b>attached</b><script>alert(1)</script></p>
                --b1
                Content-Type: image/jpeg
                Content-Disposition: attachment; filename="roof.jpg"
                Content-Transfer-Encoding: base64

                AAAA
                --b1--
                """);

        assertThat(mail.text()).isEqualTo("Hi there\n\nSee attached");
        assertThat(mail.html()).hasValueSatisfying(html -> assertThat(html).contains("<b>attached</b>"));
        assertThat(mail.attachmentNames()).isEmpty();
        assertThat(mail.files()).singleElement().satisfies(file -> {
            assertThat(file.name()).isEqualTo("roof.jpg");
            assertThat(file.inline()).isFalse();
            assertThat(file.content()).hasSize(3);
        });
    }

    @Test
    void aPictureWithAContentIdIsKeptInline() {
        FetchedMail mail = parse("""
                From: kim@example.com
                To: info@acme.co.nz
                Subject: Logo
                Content-Type: multipart/related; boundary="b1"

                --b1
                Content-Type: text/html; charset=UTF-8

                <p>Hi <img src="cid:logo@kim"></p>
                --b1
                Content-Type: image/png
                Content-ID: <logo@kim>
                Content-Transfer-Encoding: base64

                AAAA
                --b1--
                """);

        assertThat(mail.files()).singleElement().satisfies(file -> {
            assertThat(file.name()).isEqualTo("image.png");
            assertThat(file.contentId()).contains("logo@kim");
            assertThat(file.inline()).isTrue();
        });
    }

    @Test
    void theFlagsOfUnwantedMailAreRead() {
        FetchedMail mail = parse("""
                From: noreply@example.com
                To: info@acme.co.nz
                Auto-Submitted: auto-replied
                Precedence: bulk
                X-Spam-Flag: YES

                Out of office
                """);

        assertThat(mail.automatic()).isTrue();
        assertThat(mail.bulk()).isTrue();
        assertThat(mail.spam()).isTrue();
    }

    @Test
    void aDeliveryReportNamesTheMailThatCouldNotBeDelivered() {
        FetchedMail mail = parse("""
                From: Mail Delivery Subsystem <mailer-daemon@googlemail.com>
                To: info@acme.co.nz
                Subject: Delivery Status Notification (Failure)
                Auto-Submitted: auto-replied
                Content-Type: multipart/report; report-type=delivery-status; boundary="r1"

                --r1
                Content-Type: text/plain

                Address not found.
                --r1
                Content-Type: message/delivery-status

                Reporting-MTA: dns; googlemail.com
                Final-Recipient: rfc822; nobody@example.com
                Action: failed
                Status: 5.1.1
                --r1
                Content-Type: text/rfc822-headers

                From: info@acme.co.nz
                To: nobody@example.com
                Message-ID: <sent1@acme.co.nz>
                Subject: Your quote
                --r1--
                """);

        assertThat(mail.bounce()).isPresent();
        assertThat(mail.bounce().get()).containsExactly("<sent1@acme.co.nz>");
    }

    @Test
    void aReportWrittenByAnybodyElseIsNoBounce() {
        FetchedMail mail = parse("""
                From: Kim <kim@example.com>
                Return-Path: <kim@example.com>
                To: info@acme.co.nz
                Content-Type: multipart/report; report-type=delivery-status; boundary="r1"

                --r1
                Content-Type: text/rfc822-headers

                Message-ID: <sent1@acme.co.nz>
                --r1--
                """);

        assertThat(mail.bounce()).isEmpty();
    }

    @Test
    void aMessageThatIsNotMailStaysEmpty() {
        FetchedMail mail = MailParser.parse(5, new byte[0], false);

        assertThat(mail.fromEmail()).isEmpty();
        assertThat(mail.text()).isEmpty();
    }
}
