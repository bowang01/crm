package nz.co.fernwork.crm.messaging.provider;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import nz.co.fernwork.crm.messaging.spi.BroadcastEmailSender;
import nz.co.fernwork.crm.shared.mail.DeliveryException;
import nz.co.fernwork.crm.shared.mail.EmailSender;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/** Sends through the Postmark HTTP API (POST /email), plain text only, no open or link tracking. */
class PostmarkEmailSender implements EmailSender {

    private final RestClient restClient;
    private final String serverToken;
    private final String fromAddress;

    PostmarkEmailSender(RestClient restClient, String serverToken, String fromAddress) {
        this.restClient = restClient;
        this.serverToken = serverToken;
        this.fromAddress = fromAddress;
    }

    @Override
    public String send(OutgoingEmail email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("From", displayName(email.fromName()) + " <" + fromAddress + ">");
        body.put("To", email.to());
        email.replyTo().ifPresent(replyTo -> body.put("ReplyTo", replyTo));
        body.put("Subject", email.subject());
        body.put("TextBody", email.body());
        email.html().ifPresent(html -> body.put("HtmlBody", html));
        body.put("TrackOpens", false);
        body.put("TrackLinks", "None");
        body.put("MessageStream", "outbound");
        // Postmark sends the Message-ID given in Headers, so replies that name it find their conversation
        List<Map<String, String>> headers = new ArrayList<>();
        email.threading().messageId().ifPresent(id -> headers.add(header("Message-ID", id)));
        email.threading().inReplyTo().ifPresent(id -> headers.add(header("In-Reply-To", id)));
        if (!email.threading().references().isEmpty()) {
            headers.add(header("References", String.join(" ", email.threading().references())));
        }
        if (!headers.isEmpty()) {
            body.put("Headers", headers);
        }
        List<InlinePart> inline = email.html().isPresent() ? email.inline() : List.of();
        if (!email.attachments().isEmpty() || !inline.isEmpty()) {
            List<Map<String, String>> attachments = new ArrayList<>();
            for (InlinePart part : inline) {
                attachments.add(Map.of(
                        "Name",
                        part.contentId(),
                        "Content",
                        Base64.getEncoder().encodeToString(part.content()),
                        "ContentType",
                        part.contentType(),
                        "ContentID",
                        "cid:" + part.contentId()));
            }
            for (Attachment attachment : email.attachments()) {
                attachments.add(Map.of(
                        "Name",
                        attachment.name(),
                        "Content",
                        Base64.getEncoder().encodeToString(attachment.content()),
                        "ContentType",
                        attachment.contentType()));
            }
            body.put("Attachments", attachments);
        }
        return submit(body);
    }

    String sendBroadcast(BroadcastEmailSender.Email email, String stream) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("From", displayName(email.fromName()) + " <" + fromAddress + ">");
        body.put("To", email.to());
        body.put("ReplyTo", email.replyTo());
        body.put("Subject", email.subject());
        body.put("TextBody", email.body());
        body.put("TrackOpens", false);
        body.put("TrackLinks", "None");
        body.put("MessageStream", stream);
        body.put("Metadata", Map.of("campaignRecipient", email.recipientId().toString()));
        body.put(
                "Headers",
                List.of(
                        Map.of("Name", "List-Unsubscribe", "Value", "<" + email.unsubscribeUrl() + ">"),
                        Map.of("Name", "List-Unsubscribe-Post", "Value", "List-Unsubscribe=One-Click")));
        return submit(body);
    }

    private String submit(Map<String, Object> body) {
        try {
            JsonNode response = restClient
                    .post()
                    .uri("/email")
                    .header("X-Postmark-Server-Token", serverToken)
                    .header("Accept", "application/json")
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null || !response.hasNonNull("MessageID")) {
                throw new DeliveryException("PROVIDER_BAD_ANSWER", true);
            }
            return response.get("MessageID").asString();
        } catch (RestClientResponseException e) {
            // 422: the message or the address is refused, trying again cannot help. 401 and 5xx: the provider or
            // our setup is at fault, which may be fixed later. The answer body is not read: it can echo the address.
            int status = e.getStatusCode().value();
            if (status == 422) {
                throw new DeliveryException("PROVIDER_REJECTED", false);
            }
            throw new DeliveryException(status == 401 ? "PROVIDER_AUTH" : "PROVIDER_UNAVAILABLE", true);
        } catch (RestClientException e) {
            throw new DeliveryException("PROVIDER_UNAVAILABLE", true);
        }
    }

    private static Map<String, String> header(String name, String value) {
        return Map.of("Name", name, "Value", value.replaceAll("\\p{Cntrl}", ""));
    }

    /** A name that cannot break the From header: no quotes, angle brackets, commas or line breaks. */
    static String displayName(String name) {
        String cleaned = name.replaceAll("[\"<>,;\\p{Cntrl}]", " ")
                .replaceAll("\\s+", " ")
                .strip();
        return cleaned.isEmpty() ? "" : "\"" + cleaned + "\"";
    }
}
