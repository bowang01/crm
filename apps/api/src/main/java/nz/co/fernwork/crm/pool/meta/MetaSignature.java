package nz.co.fernwork.crm.pool.meta;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Checks the X-Hub-Signature-256 header Meta puts on every webhook delivery: "sha256=" and the hex HMAC-SHA256 of
 * the raw body with the app secret (docs/adr/0013-lead-ad-intake.md). Compared in constant time.
 */
final class MetaSignature {

    private static final String PREFIX = "sha256=";

    private MetaSignature() {}

    static boolean valid(String appSecret, byte[] body, Optional<String> header) {
        if (header.isEmpty() || !header.get().startsWith(PREFIX)) {
            return false;
        }
        byte[] sent;
        try {
            sent = HexFormat.of()
                    .parseHex(header.get().substring(PREFIX.length()).strip().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException notHex) {
            return false;
        }
        return MessageDigest.isEqual(sign(appSecret, body), sent);
    }

    static byte[] sign(String appSecret, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(body);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available");
        }
    }
}
