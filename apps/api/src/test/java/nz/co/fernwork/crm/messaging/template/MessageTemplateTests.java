package nz.co.fernwork.crm.messaging.template;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class MessageTemplateTests {

    private static MessageTemplate email(String name, Optional<String> subject, String html) {
        return MessageTemplate.create(MessageChannel.EMAIL, name, subject, Optional.empty(), Optional.of(html));
    }

    private static MessageTemplate sms(String name, String text) {
        return MessageTemplate.create(MessageChannel.SMS, name, Optional.empty(), Optional.of(text), Optional.empty());
    }

    @Test
    void anEmailTemplateNeedsASubjectAndAnSmsTemplateHasNone() {
        MessageTemplate email = email("Follow up", Optional.of("Hi"), "<p>Body</p>");
        MessageTemplate sms = sms("Reminder", "Body");

        assertThat(email.getSubject()).contains("Hi");
        assertThat(sms.getSubject()).isEmpty();
        assertValidationFailed(() -> email("No subject", Optional.empty(), "<p>B</p>"));
        assertValidationFailed(() -> MessageTemplate.create(
                MessageChannel.SMS, "Subject", Optional.of("Hi"), Optional.of("B"), Optional.empty()));
        assertValidationFailed(
                () -> email.change("Follow up", Optional.empty(), Optional.empty(), Optional.of("<p>B</p>")));
        assertValidationFailed(
                () -> sms.change("Reminder", Optional.empty(), Optional.of("B"), Optional.of("<p>B</p>")));
    }

    @Test
    void anEmailTemplateIsCleanedHtmlWithItsTextDerived() {
        MessageTemplate template =
                email("Quote", Optional.of("Your quote"), "<p>Kia ora {name}<script>x()</script></p><p>Thanks</p>");

        assertThat(template.getBodyHtml()).contains("<p>Kia ora {name}</p><p>Thanks</p>");
        assertThat(template.getBody()).isEqualTo("Kia ora {name}\n\nThanks");
        assertValidationFailed(() -> email("Empty", Optional.of("S"), "<p> </p>"));
    }

    @Test
    void emailTextIsLimitedToTenThousandCharactersAndSmsToOneThousand() {
        email("Max", Optional.of("S"), "<p>" + "x".repeat(10_000) + "</p>");
        sms("Max", "x".repeat(1000));

        assertValidationFailed(() -> email("Long", Optional.of("S"), "<p>" + "x".repeat(10_001) + "</p>"));
        assertValidationFailed(() -> sms("Long", "x".repeat(1001)));
    }

    @Test
    void changingKeepsTheChannelAndReplacesTheText() {
        MessageTemplate template = email("Old", Optional.of("Old subject"), "<p>Old</p>");

        template.change("New", Optional.of("New subject"), Optional.empty(), Optional.of("<p>New body</p>"));

        assertThat(template.getChannel()).isEqualTo(MessageChannel.EMAIL);
        assertThat(template.getSubject()).contains("New subject");
        assertThat(template.getBody()).isEqualTo("New body");
    }

    @Test
    void deletingHidesTheTemplate() {
        MessageTemplate template = sms("Gone", "Body");
        Instant now = Instant.parse("2026-12-21T00:00:00Z");

        template.delete(now);

        assertThat(template.getDeletedAt()).contains(now);
    }

    private static void assertValidationFailed(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
