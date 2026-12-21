package nz.co.fernwork.crm.messaging.message;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import nz.co.fernwork.crm.messaging.spi.BroadcastDeliveryListener;
import nz.co.fernwork.crm.messaging.spi.BroadcastDeliveryListener.Event;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Takes delivery news from the providers (docs/adr/0007-email-sms-and-inbox.md): Postmark's delivery, bounce and
 * spam complaint webhook and Twilio's status callback. Both have no session, so each request proves itself:
 * Postmark with the password of the Basic authentication in the webhook address, Twilio with the signature of
 * the request. Without a configured secret everything is refused.
 *
 * <p>Reviewed exception to the tenant filter (docs/architecture.md): one plain-SQL update across tenants finds
 * the message by the provider's own id and changes its status; nothing is read back. A status only moves
 * forward: a delivered message is not made failed by a late callback. Nothing about the message is logged.
 */
@Service
public class MessageDeliveryNewsService {

    private static final Logger LOG = LoggerFactory.getLogger(MessageDeliveryNewsService.class);

    private final JdbcClient jdbcClient;
    private final Clock clock;
    private final String postmarkWebhookSecret;
    private final String twilioAuthToken;
    private final String publicBaseUrl;
    private final String broadcastStream;
    private final List<BroadcastDeliveryListener> broadcastDeliveryListeners;

    MessageDeliveryNewsService(
            JdbcClient jdbcClient,
            Clock clock,
            @Value("${crm.messaging.postmark.webhook-secret:}") String postmarkWebhookSecret,
            @Value("${crm.messaging.twilio.auth-token:}") String twilioAuthToken,
            @Value("${crm.public-base-url:}") String publicBaseUrl,
            @Value("${crm.messaging.postmark.broadcast-stream:}") String broadcastStream,
            List<BroadcastDeliveryListener> broadcastDeliveryListeners) {
        this.jdbcClient = jdbcClient;
        this.clock = clock;
        this.postmarkWebhookSecret = postmarkWebhookSecret;
        this.twilioAuthToken = twilioAuthToken;
        this.publicBaseUrl = publicBaseUrl;
        this.broadcastStream = broadcastStream;
        this.broadcastDeliveryListeners = broadcastDeliveryListeners;
    }

    /** An email event from Postmark. FORBIDDEN unless the Authorization header carries the secret. */
    @Transactional
    public void emailEvent(String authorization, JsonNode event) {
        if (!postmarkPasswordMatches(authorization)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        String messageId = event.path("MessageID").asString("");
        if (messageId.isBlank()) {
            return;
        }
        if (!broadcastStream.isBlank()
                && broadcastStream.equals(event.path("MessageStream").asString(""))) {
            broadcastEvent(messageId, event);
            return;
        }
        switch (event.path("RecordType").asString("")) {
            case "Delivery" -> update(messageId, SentMessageStatus.DELIVERED, null);
            case "Bounce" -> update(messageId, SentMessageStatus.BOUNCED, "BOUNCE");
            case "SpamComplaint" -> LOG.info("A recipient marked a message as spam");
            default -> {
                // Other event types (opens, clicks, subscription changes) are not asked for and ignored
            }
        }
    }

    private void broadcastEvent(String messageId, JsonNode event) {
        String recipient = event.path("Metadata").path("campaignRecipient").asString("");
        if (recipient.length() != 36 || messageId.length() > 100) {
            return;
        }
        UUID recipientId;
        try {
            recipientId = UUID.fromString(recipient);
        } catch (IllegalArgumentException e) {
            return;
        }
        String type = event.path("RecordType").asString("");
        if (type.equals("Delivery")) {
            broadcastDeliveryListeners.forEach(listener -> listener.onEvent(recipientId, messageId, Event.DELIVERED));
        } else if (type.equals("SpamComplaint")) {
            broadcastDeliveryListeners.forEach(
                    listener -> listener.onEvent(recipientId, messageId, Event.SPAM_COMPLAINT));
        } else if (type.equals("Bounce")
                && "HardBounce".equals(event.path("Type").asString(""))) {
            broadcastDeliveryListeners.forEach(listener -> listener.onEvent(recipientId, messageId, Event.HARD_BOUNCE));
        }
    }

    /**
     * An SMS status from Twilio, with the form fields it posted. FORBIDDEN unless the signature, made with our
     * auth token over the public address of this endpoint and the sorted fields, matches.
     */
    @Transactional
    public void smsStatus(String signature, Map<String, String> fields) {
        if (!twilioSignatureMatches(signature, fields)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        String sid = fields.getOrDefault("MessageSid", "");
        if (sid.isBlank()) {
            return;
        }
        switch (fields.getOrDefault("MessageStatus", "")) {
            case "delivered" -> update(sid, SentMessageStatus.DELIVERED, null);
            case "failed", "undelivered" -> update(sid, SentMessageStatus.FAILED, "SMS_" + errorCode(fields));
            default -> {
                // queued, sending, sent: nothing to change
            }
        }
    }

    private void update(String providerMessageId, SentMessageStatus status, String errorCode) {
        // A status only moves forward: delivered or bounced after sent, failed only before delivery
        String from = status == SentMessageStatus.DELIVERED
                ? "('QUEUED', 'SENT')"
                : status == SentMessageStatus.BOUNCED ? "('SENT', 'DELIVERED')" : "('QUEUED', 'SENT')";
        Timestamp now = Timestamp.from(clock.instant());
        jdbcClient
                .sql("update sent_messages set status = ?, error_code = ?, delivered_at = ?, updated_at = ?,"
                        + " version = version + 1 where provider_message_id = ? and status in " + from)
                .params(
                        status.name(),
                        errorCode,
                        status == SentMessageStatus.DELIVERED ? now : null,
                        now,
                        providerMessageId)
                .update();
    }

    private boolean postmarkPasswordMatches(String authorization) {
        if (postmarkWebhookSecret.isBlank() || authorization == null || !authorization.startsWith("Basic ")) {
            return false;
        }
        String decoded;
        try {
            decoded = new String(
                    Base64.getDecoder().decode(authorization.substring(6).strip()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String password = decoded.substring(decoded.indexOf(':') + 1);
        return MessageDigest.isEqual(
                password.getBytes(StandardCharsets.UTF_8), postmarkWebhookSecret.getBytes(StandardCharsets.UTF_8));
    }

    private boolean twilioSignatureMatches(String signature, Map<String, String> fields) {
        if (twilioAuthToken.isBlank() || publicBaseUrl.isBlank() || signature == null) {
            return false;
        }
        StringBuilder data = new StringBuilder(publicBaseUrl + "/api/v1/public/messages/sms-status");
        new TreeMap<>(fields).forEach((name, value) -> data.append(name).append(value));
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(twilioAuthToken.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            String expected = Base64.getEncoder()
                    .encodeToString(mac.doFinal(data.toString().getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static String errorCode(Map<String, String> fields) {
        String code = fields.getOrDefault("ErrorCode", "");
        return code.matches("\\d{1,10}") ? code : "UNKNOWN";
    }
}
