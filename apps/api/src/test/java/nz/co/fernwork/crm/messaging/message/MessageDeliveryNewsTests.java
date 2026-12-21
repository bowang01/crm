package nz.co.fernwork.crm.messaging.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import nz.co.fernwork.crm.messaging.MessagingTestRecords;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Delivery news from Postmark and Twilio; secrets come from application-test.yml. */
@IntegrationTest
class MessageDeliveryNewsTests {

    private static final String EMAIL_EVENTS = "/api/v1/public/messages/email-events";
    private static final String SMS_STATUS = "/api/v1/public/messages/sms-status";
    private static final String POSTMARK_SECRET = "test-postmark-secret";
    private static final String TWILIO_TOKEN = "test-twilio-token";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Autowired
    JsonMapper jsonMapper;

    @Test
    void postmarkMustProveItselfWithTheWebhookPassword() throws Exception {
        String id = message("SENT");
        String event = "{\"RecordType\":\"Delivery\",\"MessageID\":\"" + id + "\"}";

        emailEvent(null, event).andExpect(status().isForbidden());
        emailEvent("Basic " + b64("postmark:wrong"), event).andExpect(status().isForbidden());
        emailEvent("Basic " + b64("postmark:"), event).andExpect(status().isForbidden());
        emailEvent("Bearer " + POSTMARK_SECRET, event).andExpect(status().isForbidden());
        emailEvent("Basic %%%not-base64", event).andExpect(status().isForbidden());
        emailEvent("Basic " + b64(POSTMARK_SECRET + "x"), event).andExpect(status().isForbidden());
        assertThat(stateOf(id)).isEqualTo("SENT");

        emailEvent(auth(), event).andExpect(status().isOk());
        assertThat(stateOf(id)).isEqualTo("DELIVERED");
        // Any user name works, only the password counts; a password with a colon is compared whole
        emailEvent("Basic " + b64(":" + POSTMARK_SECRET), event).andExpect(status().isOk());
    }

    @Test
    void withoutAConfiguredSecretOrTokenEverythingIsRefused() {
        MessageDeliveryNewsService unset = new MessageDeliveryNewsService(jdbcClient, Clock.systemUTC(), "", "", "");

        assertThatThrownBy(() -> unset.emailEvent("Basic " + b64("u:"), jsonMapper.readTree("{}")))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThatThrownBy(() -> unset.smsStatus("", Map.of()))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThatThrownBy(() -> unset.smsStatus("abc", Map.of()))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
    }

    @Test
    void anEmailStatusOnlyMovesForward() throws Exception {
        String queued = message("QUEUED");
        String sent = message("SENT");
        String delivered = message("DELIVERED");
        String failed = message("FAILED");

        email("Delivery", queued);
        email("Delivery", sent);
        assertThat(stateOf(queued)).isEqualTo("DELIVERED");
        assertThat(stateOf(sent)).isEqualTo("DELIVERED");
        assertThat(jdbcClient
                        .sql("select delivered_at is not null from sent_messages where provider_message_id = ?")
                        .param(sent)
                        .query(Boolean.class)
                        .single())
                .isTrue();
        // A bounce follows a sent or delivered message only
        email("Bounce", delivered);
        assertThat(stateOf(delivered)).isEqualTo("BOUNCED");
        assertThat(jdbcClient
                        .sql("select error_code from sent_messages where provider_message_id = ?")
                        .param(delivered)
                        .query(String.class)
                        .single())
                .isEqualTo("BOUNCE");
        email("Bounce", sent);
        assertThat(stateOf(sent)).isEqualTo("BOUNCED");
        // Late or odd news changes nothing
        email("Delivery", sent);
        String stillQueued = message("QUEUED");
        email("Bounce", stillQueued);
        email("Bounce", failed);
        email("Delivery", failed);
        assertThat(stateOf(sent)).isEqualTo("BOUNCED");
        assertThat(stateOf(stillQueued)).isEqualTo("QUEUED");
        assertThat(stateOf(failed)).isEqualTo("FAILED");
    }

    @Test
    void otherEmailEventsAndUnknownMessagesAreAcceptedAndIgnored() throws Exception {
        String id = message("SENT");

        for (String type : new String[] {"SpamComplaint", "Open", "Click", "SubscriptionChange", "Unknown"}) {
            email(type, id);
        }
        emailEvent(auth(), "{\"RecordType\":\"Delivery\"}").andExpect(status().isOk());
        emailEvent(auth(), "{\"RecordType\":\"Delivery\",\"MessageID\":\" \"}").andExpect(status().isOk());
        emailEvent(auth(), "{\"MessageID\":\"" + id + "\"}").andExpect(status().isOk());
        email("Delivery", "no-such-message");
        assertThat(stateOf(id)).isEqualTo("SENT");
        emailEvent(auth(), "not json").andExpect(status().isBadRequest());
    }

    @Test
    void twilioMustSignItsRequestWithTheAuthTokenAndThePublicAddress() throws Exception {
        String id = message("SENT");
        Map<String, String> fields = Map.of("MessageSid", id, "MessageStatus", "delivered", "To", "+64211234567");
        String good = sign(TWILIO_TOKEN, "https://crm.test" + SMS_STATUS, fields);

        smsStatus(null, fields).andExpect(status().isForbidden());
        smsStatus("", fields).andExpect(status().isForbidden());
        smsStatus(sign("other-token", "https://crm.test" + SMS_STATUS, fields), fields)
                .andExpect(status().isForbidden());
        smsStatus(sign(TWILIO_TOKEN, "https://evil.test" + SMS_STATUS, fields), fields)
                .andExpect(status().isForbidden());
        // A signature of other fields does not fit these
        smsStatus(good, Map.of("MessageSid", id, "MessageStatus", "failed", "To", "+64211234567"))
                .andExpect(status().isForbidden());
        assertThat(stateOf(id)).isEqualTo("SENT");

        smsStatus(good, fields).andExpect(status().isOk());
        assertThat(stateOf(id)).isEqualTo("DELIVERED");
    }

    @Test
    void anSmsStatusOnlyMovesForwardAndKeepsOnlyANumericErrorCode() throws Exception {
        String sent = message("SENT");
        String queued = message("QUEUED");
        String delivered = message("DELIVERED");
        String bounced = message("BOUNCED");
        String odd = message("SENT");
        String ignored = message("SENT");

        sms(sent, "failed", "30003");
        sms(queued, "undelivered", "30005");
        sms(odd, "failed", "<script>");
        sms(delivered, "failed", "30003");
        sms(bounced, "delivered", null);
        for (String progress : new String[] {"queued", "sending", "sent", "", "weird"}) {
            sms(ignored, progress, null);
        }
        smsStatus(
                        sign(TWILIO_TOKEN, "https://crm.test" + SMS_STATUS, Map.of("MessageStatus", "delivered")),
                        Map.of("MessageStatus", "delivered"))
                .andExpect(status().isOk());

        assertThat(stateOf(sent)).isEqualTo("FAILED");
        assertThat(errorCode(sent)).isEqualTo("SMS_30003");
        assertThat(stateOf(queued)).isEqualTo("FAILED");
        assertThat(errorCode(queued)).isEqualTo("SMS_30005");
        assertThat(errorCode(odd)).isEqualTo("SMS_UNKNOWN");
        assertThat(stateOf(delivered)).isEqualTo("DELIVERED");
        assertThat(stateOf(bounced)).isEqualTo("BOUNCED");
        assertThat(stateOf(ignored)).isEqualTo("SENT");
        sms(sent, "delivered", null);
        assertThat(stateOf(sent)).isEqualTo("FAILED");
    }

    private void email(String type, String providerId) throws Exception {
        emailEvent(auth(), "{\"RecordType\":\"" + type + "\",\"MessageID\":\"" + providerId + "\"}")
                .andExpect(status().isOk());
    }

    private void sms(String providerId, String messageStatus, String errorCode) throws Exception {
        Map<String, String> fields = new TreeMap<>(Map.of("MessageSid", providerId, "MessageStatus", messageStatus));
        if (errorCode != null) {
            fields.put("ErrorCode", errorCode);
        }
        smsStatus(sign(TWILIO_TOKEN, "https://crm.test" + SMS_STATUS, fields), fields)
                .andExpect(status().isOk());
    }

    private ResultActions emailEvent(String authorization, String json) throws Exception {
        MockHttpServletRequestBuilder request =
                post(EMAIL_EVENTS).contentType(MediaType.APPLICATION_JSON).content(json);
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return mockMvc.perform(request);
    }

    private ResultActions smsStatus(String signature, Map<String, String> fields) throws Exception {
        MockHttpServletRequestBuilder request = post(SMS_STATUS).contentType(MediaType.APPLICATION_FORM_URLENCODED);
        fields.forEach(request::param);
        if (signature != null) {
            request.header("X-Twilio-Signature", signature);
        }
        return mockMvc.perform(request);
    }

    private static String auth() {
        return "Basic " + b64("postmark:" + POSTMARK_SECRET);
    }

    private static String b64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Twilio's rule: HMAC-SHA1 over the address and the fields sorted by name, name and value joined. */
    private static String sign(String token, String url, Map<String, String> fields) throws Exception {
        StringBuilder data = new StringBuilder(url);
        new TreeMap<>(fields).forEach((name, value) -> data.append(name).append(value));
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return Base64.getEncoder().encodeToString(mac.doFinal(data.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private String stateOf(String providerId) {
        return jdbcClient
                .sql("select status from sent_messages where provider_message_id = ?")
                .param(providerId)
                .query(String.class)
                .single();
    }

    private String errorCode(String providerId) {
        return jdbcClient
                .sql("select error_code from sent_messages where provider_message_id = ?")
                .param(providerId)
                .query(String.class)
                .single();
    }

    /** A message in the given state with its own provider id, made through the API so its rows are real. */
    private String message(String state) throws Exception {
        UUID tenant = testData.createTenant("Delivery News " + UUID.randomUUID());
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", null);
        String body = mockMvc.perform(rep.json(
                        post("/api/v1/messages/email"),
                        "{\"customerId\":\"" + customerId
                                + "\",\"to\":\"aroha@example.co.nz\",\"subject\":\"S\",\"body\":\"B\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String providerId = "pid-" + UUID.randomUUID();
        jdbcClient
                .sql("update sent_messages set status = ?, provider_message_id = ? where id = ?")
                .params(state, providerId, UUID.fromString(JsonPath.read(body, "$.id")))
                .update();
        return providerId;
    }
}
