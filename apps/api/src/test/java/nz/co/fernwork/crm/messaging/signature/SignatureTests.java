package nz.co.fernwork.crm.messaging.signature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class SignatureTests {

    private static final UUID MINE = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    @Test
    void aSignatureKeepsOnlyTheMembersOwnPictures() {
        EmailSignature signature = EmailSignature.write(
                UUID.randomUUID(),
                "<p>Aroha</p><img src=\"/api/v1/me/signature/images/" + MINE + "\">"
                        + "<img src=\"/api/v1/me/signature/images/" + OTHER + "\">"
                        + "<img src=\"https://tracker.example/x.png\">",
                Set.of(MINE));

        assertThat(signature.getBodyHtml())
                .contains("/api/v1/me/signature/images/" + MINE)
                .doesNotContain(OTHER.toString())
                .doesNotContain("tracker");
    }

    @Test
    void anEmptyOrTooLongSignatureIsRefused() {
        assertCode(
                () -> EmailSignature.write(UUID.randomUUID(), "<p> </p><script>x()</script>", Set.of()),
                ErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> EmailSignature.write(UUID.randomUUID(), "<p>" + "x".repeat(20_001) + "</p>", Set.of()),
                ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void aPictureIsASmallPngOrJpgAndAMemberHasAtMostTwo() {
        assertThatCode(() -> SignatureImage.check("image/png", 100 * 1024, 1)).doesNotThrowAnyException();
        assertThatCode(() -> SignatureImage.check("image/jpeg", 1, 0)).doesNotThrowAnyException();
        assertCode(() -> SignatureImage.check("image/gif", 1, 0), ErrorCode.FILE_TYPE_NOT_ALLOWED);
        assertCode(() -> SignatureImage.check("image/png", 100 * 1024 + 1, 0), ErrorCode.FILE_TOO_LARGE);
        assertCode(() -> SignatureImage.check("image/png", 1, 2), ErrorCode.CONFLICT);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(code));
    }
}
