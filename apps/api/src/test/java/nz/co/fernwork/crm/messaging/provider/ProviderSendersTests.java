package nz.co.fernwork.crm.messaging.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.messaging.provider.SmsSender.OutgoingSms;
import nz.co.fernwork.crm.shared.mail.DeliveryException;
import nz.co.fernwork.crm.shared.mail.EmailSender.Attachment;
import nz.co.fernwork.crm.shared.mail.EmailSender.OutgoingEmail;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** The real senders against a fake provider: what they send, and which failures are worth trying again. */
class ProviderSendersTests {

    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://provider.test");
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();

    @Test
    void senderIdsAreMadeOfLettersAndDigitsAndAtMostElevenCharacters() {
        assertThat(TwilioSmsSender.senderId("Kauri Ltd")).isEqualTo("Kauri Ltd");
        assertThat(TwilioSmsSender.senderId("Kauri & Sons (NZ) Ltd.")).isEqualTo("Kauri  Sons");
        assertThat(TwilioSmsSender.senderId("Fernwork Builders Auckland")).isEqualTo("Fernwork Bu");
        // Cutting at 11 must not leave a trailing space
        assertThat(TwilioSmsSender.senderId("Fernworks  Builders")).isEqualTo("Fernworks");
        assertThat(TwilioSmsSender.senderId("  Padded  ")).isEqualTo("Padded");
    }

    @Test
    void aSenderIdWithoutALetterFallsBackToTheProductName() {
        assertThat(TwilioSmsSender.senderId("")).isEqualTo("CRM");
        assertThat(TwilioSmsSender.senderId("   ")).isEqualTo("CRM");
        assertThat(TwilioSmsSender.senderId("12345")).isEqualTo("CRM");
        assertThat(TwilioSmsSender.senderId("!!! ???")).isEqualTo("CRM");
        assertThat(TwilioSmsSender.senderId("A1")).isEqualTo("A1");
    }

    @Test
    void aDisplayNameCannotBreakTheFromHeader() {
        assertThat(PostmarkEmailSender.displayName("Ben Jones (Kauri Ltd)")).isEqualTo("\"Ben Jones (Kauri Ltd)\"");
        assertThat(PostmarkEmailSender.displayName("Evil\" <x@evil.com>, y@evil.com; z"))
                .isEqualTo("\"Evil x@evil.com y@evil.com z\"");
        assertThat(PostmarkEmailSender.displayName("Line\r\nBreak\tTab")).isEqualTo("\"Line Break Tab\"");
        assertThat(PostmarkEmailSender.displayName("")).isEmpty();
        assertThat(PostmarkEmailSender.displayName(" <>\" ")).isEmpty();
    }

    @Test
    void postmarkGetsPlainTextWithoutTrackingAndReturnsTheMessageId() {
        server.expect(requestTo("https://provider.test/email"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Postmark-Server-Token", "token-1"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"TrackOpens\":false")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"TrackLinks\":\"None\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"TextBody\":\"Hello\"")))
                .andExpect(content()
                        .string(org.hamcrest.Matchers.containsString(
                                "\"From\":\"\\\"Ben (Kauri)\\\" <noreply@mail.test>\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"Attachments\"")))
                .andRespond(withSuccess("{\"MessageID\":\"pm-123\"}", MediaType.APPLICATION_JSON));

        String id =
                postmark().send(email(List.of(new Attachment("Quote 1.pdf", "application/pdf", new byte[] {1, 2}))));

        assertThat(id).isEqualTo("pm-123");
        server.verify();
    }

    @Test
    void postmarkSendsNoAttachmentsFieldWhenThereAreNone() {
        server.expect(requestTo("https://provider.test/email"))
                .andExpect(content()
                        .string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Attachments"))))
                .andRespond(withSuccess("{\"MessageID\":\"pm-1\"}", MediaType.APPLICATION_JSON));

        assertThat(postmark().send(email(List.of()))).isEqualTo("pm-1");
    }

    @Test
    void postmarkRefusalOfTheAddressIsNotRetriedButOtherTroubleIs() {
        assertFailure(HttpStatus.UNPROCESSABLE_CONTENT, "PROVIDER_REJECTED", false);
        assertFailure(HttpStatus.UNAUTHORIZED, "PROVIDER_AUTH", true);
        assertFailure(HttpStatus.INTERNAL_SERVER_ERROR, "PROVIDER_UNAVAILABLE", true);
        assertFailure(HttpStatus.TOO_MANY_REQUESTS, "PROVIDER_UNAVAILABLE", true);
    }

    @Test
    void postmarkAnswerWithoutAMessageIdIsATemporaryFailure() {
        server.expect(requestTo("https://provider.test/email"))
                .andRespond(withSuccess("{\"ErrorCode\":0}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> postmark().send(email(List.of())))
                .isInstanceOfSatisfying(DeliveryException.class, e -> {
                    assertThat(e.code()).isEqualTo("PROVIDER_BAD_ANSWER");
                    assertThat(e.retryable()).isTrue();
                });
    }

    @Test
    void twilioGetsTheSenderIdAndTheCallbackAndReturnsTheSid() {
        server.expect(requestTo("https://provider.test/2010-04-01/Accounts/AC1/Messages.json"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", org.hamcrest.Matchers.startsWith("Basic ")))
                .andExpect(content()
                        .formDataContains(java.util.Map.of(
                                "To", "+64211234567",
                                "From", "Kauri Ltd",
                                "Body", "Hello",
                                "StatusCallback", "https://crm.test/api/v1/public/messages/sms-status")))
                .andRespond(withSuccess("{\"sid\":\"SM123\"}", MediaType.APPLICATION_JSON));

        assertThat(twilio("https://crm.test/api/v1/public/messages/sms-status").send(sms()))
                .isEqualTo("SM123");
        server.verify();
    }

    @Test
    void twilioWithoutACallbackAddressSendsNoCallback() {
        server.expect(requestTo("https://provider.test/2010-04-01/Accounts/AC1/Messages.json"))
                .andExpect(content()
                        .string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("StatusCallback"))))
                .andRespond(withSuccess("{\"sid\":\"SM1\"}", MediaType.APPLICATION_JSON));

        assertThat(twilio("").send(sms())).isEqualTo("SM1");
    }

    @Test
    void twilioRefusalIsNotRetriedButOtherTroubleIs() {
        for (HttpStatus status : List.of(HttpStatus.BAD_REQUEST, HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND)) {
            MockRestServiceServer fresh = freshServer();
            fresh.expect(requestTo("https://provider.test/2010-04-01/Accounts/AC1/Messages.json"))
                    .andRespond(withStatus(status));
            assertThatThrownBy(() -> twilio("").send(sms())).isInstanceOfSatisfying(DeliveryException.class, e -> {
                assertThat(e.code()).isEqualTo("PROVIDER_REJECTED");
                assertThat(e.retryable()).isFalse();
            });
        }
        for (HttpStatus status : List.of(HttpStatus.UNAUTHORIZED, HttpStatus.SERVICE_UNAVAILABLE)) {
            MockRestServiceServer fresh = freshServer();
            fresh.expect(requestTo("https://provider.test/2010-04-01/Accounts/AC1/Messages.json"))
                    .andRespond(withStatus(status));
            assertThatThrownBy(() -> twilio("").send(sms())).isInstanceOfSatisfying(DeliveryException.class, e -> {
                assertThat(e.code())
                        .isEqualTo(status == HttpStatus.UNAUTHORIZED ? "PROVIDER_AUTH" : "PROVIDER_UNAVAILABLE");
                assertThat(e.retryable()).isTrue();
            });
        }
    }

    private void assertFailure(HttpStatus status, String code, boolean retryable) {
        MockRestServiceServer fresh = freshServer();
        fresh.expect(requestTo("https://provider.test/email")).andRespond(withStatus(status));
        assertThatThrownBy(() -> postmark().send(email(List.of())))
                .isInstanceOfSatisfying(DeliveryException.class, e -> {
                    assertThat(e.code()).isEqualTo(code);
                    assertThat(e.retryable()).isEqualTo(retryable);
                });
    }

    /** A new client bound to a new fake server, which becomes the one the senders use. */
    private MockRestServiceServer freshServer() {
        RestClient.Builder next = RestClient.builder().baseUrl("https://provider.test");
        MockRestServiceServer fresh = MockRestServiceServer.bindTo(next).build();
        current = next;
        return fresh;
    }

    private RestClient.Builder current = builder;

    private PostmarkEmailSender postmark() {
        return new PostmarkEmailSender(current.build(), "token-1", "noreply@mail.test");
    }

    private TwilioSmsSender twilio(String callback) {
        return new TwilioSmsSender(current.build(), "AC1", "secret", callback);
    }

    private static OutgoingEmail email(List<Attachment> attachments) {
        return new OutgoingEmail(
                "Ben (Kauri)",
                "aroha@example.co.nz",
                Optional.of("reply+abc@in.test"),
                "Subject",
                "Hello",
                attachments);
    }

    private static OutgoingSms sms() {
        return new OutgoingSms("Kauri Ltd", "+64211234567", "Hello");
    }
}
