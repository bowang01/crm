package nz.co.fernwork.crm.shared.crypto;

import java.security.SecureRandom;
import java.util.Base64;

/** The secret in the link of a public page (quote answer, review): 32 random bytes as 43 base64url characters. */
public final class LinkTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private LinkTokens() {}

    public static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
