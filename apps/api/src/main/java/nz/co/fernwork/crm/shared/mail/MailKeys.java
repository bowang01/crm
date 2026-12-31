package nz.co.fernwork.crm.shared.mail;

import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * The random, lowercase part of a mail address (docs/adr/0007-email-sms-and-inbox.md): 128 random bits as 32 hex
 * characters. Lowercase, because mail systems may change the case of an address.
 */
public final class MailKeys {

    private static final SecureRandom RANDOM = new SecureRandom();

    private MailKeys() {}

    public static String generate() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
