package nz.co.fernwork.crm.shared.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class TokenCipherTests {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String OTHER_KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    @Test
    void aTokenComesBackAsItWas() {
        TokenCipher cipher = TokenCipher.withKey(KEY);

        String encrypted = cipher.encrypt("refresh-token-value");

        assertThat(encrypted).doesNotContain("refresh-token-value");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("refresh-token-value");
    }

    @Test
    void theSameTokenIsEncryptedDifferentlyEachTime() {
        TokenCipher cipher = TokenCipher.withKey(KEY);

        assertThat(cipher.encrypt("token")).isNotEqualTo(cipher.encrypt("token"));
    }

    @Test
    void anotherKeyOrAChangedTextCannotDecrypt() {
        String encrypted = TokenCipher.withKey(KEY).encrypt("token");
        byte[] bytes = Base64.getDecoder().decode(encrypted);
        bytes[bytes.length - 1] ^= 1;

        assertThatThrownBy(() -> TokenCipher.withKey(OTHER_KEY).decrypt(encrypted))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        TokenCipher.withKey(KEY).decrypt(Base64.getEncoder().encodeToString(bytes)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theKeyMustBe32Bytes() {
        assertThatThrownBy(() -> TokenCipher.withKey(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> TokenCipher.withKey("not base64!")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void withoutAKeyNothingIsEncrypted() {
        TokenCipher cipher = TokenCipher.unavailable();

        assertThat(cipher.available()).isFalse();
        assertThatThrownBy(() -> cipher.encrypt("token"))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.INTEGRATION_NOT_CONFIGURED));
    }
}
