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

    @Test
    void anEmailTemplateNeedsASubjectAndAnSmsTemplateHasNone() {
        MessageTemplate email = MessageTemplate.create(MessageChannel.EMAIL, "Follow up", Optional.of("Hi"), "Body");
        MessageTemplate sms = MessageTemplate.create(MessageChannel.SMS, "Reminder", Optional.empty(), "Body");

        assertThat(email.getSubject()).contains("Hi");
        assertThat(sms.getSubject()).isEmpty();
        assertValidationFailed(() -> MessageTemplate.create(MessageChannel.EMAIL, "No subject", Optional.empty(), "B"));
        assertValidationFailed(() -> MessageTemplate.create(MessageChannel.SMS, "Subject", Optional.of("Hi"), "B"));
        assertValidationFailed(() -> email.change("Follow up", Optional.empty(), "Body"));
        assertValidationFailed(() -> sms.change("Reminder", Optional.of("Hi"), "Body"));
    }

    @Test
    void emailTextIsLimitedToFiveThousandCharactersAndSmsToOneThousand() {
        MessageTemplate.create(MessageChannel.EMAIL, "Max", Optional.of("S"), "x".repeat(5000));
        MessageTemplate.create(MessageChannel.SMS, "Max", Optional.empty(), "x".repeat(1000));

        assertValidationFailed(
                () -> MessageTemplate.create(MessageChannel.EMAIL, "Long", Optional.of("S"), "x".repeat(5001)));
        assertValidationFailed(
                () -> MessageTemplate.create(MessageChannel.SMS, "Long", Optional.empty(), "x".repeat(1001)));
    }

    @Test
    void changingKeepsTheChannelAndReplacesTheText() {
        MessageTemplate template =
                MessageTemplate.create(MessageChannel.EMAIL, "Old", Optional.of("Old subject"), "Old");

        template.change("New", Optional.of("New subject"), "New body");

        assertThat(template.getChannel()).isEqualTo(MessageChannel.EMAIL);
        assertThat(template.getSubject()).contains("New subject");
        assertThat(template.getBody()).isEqualTo("New body");
    }

    @Test
    void deletingHidesTheTemplate() {
        MessageTemplate template = MessageTemplate.create(MessageChannel.SMS, "Gone", Optional.empty(), "Body");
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
