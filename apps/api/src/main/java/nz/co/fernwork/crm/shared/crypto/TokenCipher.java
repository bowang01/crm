package nz.co.fernwork.crm.shared.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * Encrypts the tokens of outside services before they are stored (docs/adr/0009). AES-256-GCM with a random
 * nonce in front of the cipher text, as base64 text. Without a key (not configured) it refuses to work.
 */
public final class TokenCipher {

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    private TokenCipher(SecretKeySpec key) {
        this.key = key;
    }

    /** A cipher for a base64 key of exactly 32 bytes. */
    public static TokenCipher withKey(String base64Key) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Key.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("crm.integrations.token-key is not base64");
        }
        if (bytes.length != 32) {
            throw new IllegalStateException("crm.integrations.token-key must be 32 bytes");
        }
        return new TokenCipher(new SecretKeySpec(bytes, "AES"));
    }

    /** A cipher that refuses to encrypt or decrypt: INTEGRATION_NOT_CONFIGURED. */
    public static TokenCipher unavailable() {
        return new TokenCipher(null);
    }

    public boolean available() {
        return key != null;
    }

    public String encrypt(String plain) {
        requireKey();
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder()
                    .encodeToString(ByteBuffer.allocate(nonce.length + encrypted.length)
                            .put(nonce)
                            .put(encrypted)
                            .array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The token could not be encrypted");
        }
    }

    /** The plain text, or IllegalArgumentException when the text was not made with this key. */
    public String decrypt(String encrypted) {
        requireKey();
        try {
            byte[] all = Base64.getDecoder().decode(encrypted);
            if (all.length <= NONCE_BYTES) {
                throw new IllegalArgumentException("The token is too short");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, NONCE_BYTES));
            return new String(cipher.doFinal(all, NONCE_BYTES, all.length - NONCE_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("The token cannot be decrypted with this key");
        }
    }

    private void requireKey() {
        if (key == null) {
            throw new CrmException(ErrorCode.INTEGRATION_NOT_CONFIGURED);
        }
    }
}
