package nz.co.fernwork.crm.messaging.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class EmailBodyTests {

    @Test
    void htmlIsCleanedAndItsTextMadeFromIt() {
        EmailBody body = EmailBody.of(Optional.empty(), Optional.of("<p>Kia ora <b>Kim</b></p><script>x()</script>"));

        assertThat(body.html()).contains("<p>Kia ora <b>Kim</b></p>");
        assertThat(body.text()).isEqualTo("Kia ora Kim");
    }

    @Test
    void plainTextIsSentWithoutHtml() {
        EmailBody body = EmailBody.of(Optional.of("  Kia ora  "), Optional.empty());

        assertThat(body.text()).isEqualTo("Kia ora");
        assertThat(body.html()).isEmpty();
    }

    @Test
    void exactlyOneNonEmptyTextIsNeeded() {
        assertValidationFailed(() -> EmailBody.of(Optional.empty(), Optional.empty()));
        assertValidationFailed(() -> EmailBody.of(Optional.of("Hi"), Optional.of("<p>Hi</p>")));
        assertValidationFailed(() -> EmailBody.of(Optional.of("  "), Optional.empty()));
        assertValidationFailed(() -> EmailBody.of(Optional.empty(), Optional.of("<p><script>x()</script></p>")));
    }

    @Test
    void theTextIsAtMostTenThousandCharacters() {
        EmailBody.of(Optional.empty(), Optional.of("<p>" + "x".repeat(10_000) + "</p>"));

        assertValidationFailed(() -> EmailBody.of(Optional.empty(), Optional.of("<p>" + "x".repeat(10_001) + "</p>")));
    }

    private static void assertValidationFailed(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
