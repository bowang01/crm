package nz.co.fernwork.crm.invoicing.invoice;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Checks the x-xero-signature header Xero puts on every webhook delivery: the base64 HMAC-SHA256 of the raw body
 * with the webhook key (docs/adr/0015). Compared in constant time.
 */
final class XeroSignature {

    private XeroSignature() {}

    static boolean valid(String webhookKey, byte[] body, Optional<String> header) {
        if (header.isEmpty()) {
            return false;
        }
        byte[] sent;
        try {
            sent = Base64.getDecoder().decode(header.get().strip());
        } catch (IllegalArgumentException notBase64) {
            return false;
        }
        return MessageDigest.isEqual(sign(webhookKey, body), sent);
    }

    static byte[] sign(String webhookKey, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(body);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available");
        }
    }
}
