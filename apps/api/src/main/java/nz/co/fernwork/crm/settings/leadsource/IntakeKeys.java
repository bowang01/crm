package nz.co.fernwork.crm.settings.leadsource;

import java.security.SecureRandom;
import java.util.Base64;

/** Makes the random keys of intake addresses: 32 random bytes, URL-safe, 43 characters. */
final class IntakeKeys {

    private static final SecureRandom RANDOM = new SecureRandom();

    private IntakeKeys() {}

    static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
