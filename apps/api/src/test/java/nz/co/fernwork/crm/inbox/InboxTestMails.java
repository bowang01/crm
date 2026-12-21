package nz.co.fernwork.crm.inbox;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Builds the JSON that Postmark posts for an inbound mail and posts it to the webhook. */
public final class InboxTestMails {

    public static final String DOMAIN = "inbound.test.crm";
    public static final String SECRET = "test-inbound-secret";
    public static final String URL = "/api/v1/public/inbound/email";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private InboxTestMails() {}

    public static String basic(String password) {
        return "Basic " + Base64.getEncoder().encodeToString(("postmark:" + password).getBytes(StandardCharsets.UTF_8));
    }

    /** A mail to the local part at the inbound domain, from the sender, with a fresh Message-ID. */
    public static Mail mail(String localPart, String fromEmail) {
        return new Mail(localPart + "@" + DOMAIN, fromEmail);
    }

    public static ResultActions deliver(MockMvc mockMvc, Mail mail) throws Exception {
        return deliver(mockMvc, basic(SECRET), mail.json());
    }

    public static ResultActions deliver(MockMvc mockMvc, String authorization, String json) throws Exception {
        MockHttpServletRequestBuilder request =
                post(URL).contentType(MediaType.APPLICATION_JSON).content(json);
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return mockMvc.perform(request);
    }

    public static final class Mail {
        private final Map<String, Object> fields = new LinkedHashMap<>();
        private final List<Map<String, String>> headers = new ArrayList<>();
        private final List<Map<String, String>> attachments = new ArrayList<>();
        private boolean messageIdSet;

        private Mail(String recipient, String fromEmail) {
            fields.put("OriginalRecipient", recipient);
            fields.put("From", fromEmail);
            fields.put("FromFull", Map.of("Email", fromEmail));
            fields.put("Subject", "Hello");
            fields.put("TextBody", "Some text");
        }

        public Mail put(String name, Object value) {
            fields.put(name, value);
            return this;
        }

        public Mail from(String email) {
            fields.put("From", email);
            fields.put("FromFull", Map.of("Email", email));
            return this;
        }

        public Mail noSender() {
            fields.remove("From");
            fields.remove("FromFull");
            return this;
        }

        public Mail name(String name) {
            return put("FromName", name);
        }

        public Mail subject(String subject) {
            return put("Subject", subject);
        }

        public Mail text(String text) {
            return put("TextBody", text);
        }

        public Mail html(String html) {
            fields.remove("TextBody");
            return put("HtmlBody", html);
        }

        public Mail replyTo(String address) {
            return put("ReplyTo", address);
        }

        public Mail date(String rfc1123) {
            return put("Date", rfc1123);
        }

        public Mail header(String name, String value) {
            headers.add(Map.of("Name", name, "Value", value));
            return this;
        }

        public Mail messageId(String id) {
            messageIdSet = true;
            return header("Message-ID", id);
        }

        public Mail attachment(String name) {
            attachments.add(Map.of("Name", name, "ContentType", "application/pdf"));
            return this;
        }

        public String json() {
            if (!messageIdSet) {
                headers.add(Map.of("Name", "Message-ID", "Value", "<" + UUID.randomUUID() + "@mail.test>"));
                messageIdSet = true;
            }
            fields.put("Headers", headers);
            fields.put("Attachments", attachments);
            return JSON.writeValueAsString(fields);
        }
    }
}
