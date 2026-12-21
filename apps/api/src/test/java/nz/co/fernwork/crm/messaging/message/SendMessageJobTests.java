package nz.co.fernwork.crm.messaging.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import nz.co.fernwork.crm.messaging.MessagingTestRecords;
import nz.co.fernwork.crm.messaging.provider.SmsSender;
import nz.co.fernwork.crm.messaging.provider.SmsSender.OutgoingSms;
import nz.co.fernwork.crm.shared.mail.DeliveryException;
import nz.co.fernwork.crm.shared.mail.EmailSender;
import nz.co.fernwork.crm.shared.mail.EmailSender.OutgoingEmail;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** The background job, called directly (the JobRunr server is off in tests), with spies on the local senders. */
@IntegrationTest
class SendMessageJobTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Autowired
    SendMessageJob sendMessageJob;

    @MockitoSpyBean
    EmailSender emailSender;

    @MockitoSpyBean
    SmsSender smsSender;

    @Test
    void sendingTheMessageAddsItToTheQueueAfterTheCommit() throws Exception {
        Fixture f = fixture("Job Queue Ltd");

        String id = f.sendEmail(null);

        assertThat(jobs(id, "ENQUEUED")).isEqualTo(1);
        verify(emailSender, never()).send(any());
    }

    @Test
    void anEmailIsHandedToTheProviderOnceAndMarkedSent() throws Exception {
        Fixture f = fixture("Job Email Ltd");
        String id = f.sendEmail(null);

        sendMessageJob.send(f.tenant, UUID.fromString(id), 1);

        ArgumentCaptor<OutgoingEmail> email = ArgumentCaptor.forClass(OutgoingEmail.class);
        verify(emailSender).send(email.capture());
        assertThat(email.getValue().to()).isEqualTo("aroha@example.co.nz");
        assertThat(email.getValue().fromName()).isEqualTo("Test User (Job Email Ltd)");
        assertThat(email.getValue().subject()).isEqualTo("Hello");
        assertThat(email.getValue().body()).isEqualTo("Body");
        assertThat(email.getValue().replyTo()).isPresent();
        assertThat(email.getValue().attachments()).isEmpty();
        Map<String, Object> row = row(id);
        assertThat(row).containsEntry("status", "SENT");
        assertThat((String) row.get("provider_message_id")).startsWith("local-");
        assertThat(row.get("sent_at")).isNotNull();
        assertThat(row.get("error_code")).isNull();

        // A message that is not queued any more is left alone
        sendMessageJob.send(f.tenant, UUID.fromString(id), 1);
        verify(emailSender, times(1)).send(any());
    }

    @Test
    void anSmsIsSentFromTheBusinessNameAsSenderId() throws Exception {
        Fixture f = fixture("Job Sms Ltd");
        String id = f.sendSms();

        sendMessageJob.send(f.tenant, UUID.fromString(id), 1);

        ArgumentCaptor<OutgoingSms> sms = ArgumentCaptor.forClass(OutgoingSms.class);
        verify(smsSender).send(sms.capture());
        assertThat(sms.getValue().to()).isEqualTo("+64215551234");
        assertThat(sms.getValue().fromName()).isEqualTo("Job Sms Ltd");
        assertThat(sms.getValue().body()).isEqualTo("On my way");
        assertThat(row(id)).containsEntry("status", "SENT");
    }

    // BUSINESS BUG, not fixed here: the job renders the PDF without a signed-in member, but the letterhead
    // (QuoteLetterheadService -> TenantSettingsService / TenantProfileService) calls CurrentUser.requireMember()
    // and throws TENANT_REQUIRED, so every email with a quote stays QUEUED. Enable this test once fixed.
    @Test
    void aQuoteIsAttachedAsAPdf() throws Exception {
        Fixture f = fixture("Job Quote Ltd");
        String id = f.sendEmail(f.quoteId);

        sendMessageJob.send(f.tenant, UUID.fromString(id), 1);

        ArgumentCaptor<OutgoingEmail> email = ArgumentCaptor.forClass(OutgoingEmail.class);
        verify(emailSender).send(email.capture());
        assertThat(email.getValue().attachments()).hasSize(1);
        assertThat(email.getValue().attachments().getFirst().name())
                .startsWith("Quote ")
                .endsWith(".pdf");
        assertThat(email.getValue().attachments().getFirst().contentType()).isEqualTo("application/pdf");
        assertThat(new String(email.getValue().attachments().getFirst().content(), 0, 4))
                .isEqualTo("%PDF");
        assertThat(row(id)).containsEntry("status", "SENT");
    }

    @Test
    void aRefusedAddressFailsAtOnceWithoutAnotherTry() throws Exception {
        Fixture f = fixture("Job Refused Ltd");
        String id = f.sendEmail(null);
        doThrow(new DeliveryException("PROVIDER_REJECTED", false))
                .when(emailSender)
                .send(any());

        sendMessageJob.send(f.tenant, UUID.fromString(id), 1);

        assertThat(row(id)).containsEntry("status", "FAILED").containsEntry("error_code", "PROVIDER_REJECTED");
        assertThat(jobs(id, "SCHEDULED")).isZero();
        // A failed message is not sent again
        sendMessageJob.send(f.tenant, UUID.fromString(id), 2);
        verify(emailSender, times(1)).send(any());
    }

    @Test
    void providerTroubleIsTriedAgainTwiceThenTheMessageFails() throws Exception {
        Fixture f = fixture("Job Retry Ltd");
        String id = f.sendSms();
        doThrow(new DeliveryException("PROVIDER_UNAVAILABLE", true))
                .when(smsSender)
                .send(any());

        sendMessageJob.send(f.tenant, UUID.fromString(id), 1);
        assertThat(row(id)).containsEntry("status", "QUEUED");
        assertThat(jobs(id, "SCHEDULED")).isEqualTo(1);
        sendMessageJob.send(f.tenant, UUID.fromString(id), 2);
        assertThat(row(id)).containsEntry("status", "QUEUED");
        assertThat(jobs(id, "SCHEDULED")).isEqualTo(2);
        sendMessageJob.send(f.tenant, UUID.fromString(id), SendMessageJob.MAX_ATTEMPTS);

        assertThat(row(id)).containsEntry("status", "FAILED").containsEntry("error_code", "PROVIDER_UNAVAILABLE");
        assertThat(jobs(id, "SCHEDULED")).isEqualTo(2);
        verify(smsSender, times(3)).send(any());
    }

    @Test
    void aTryThatWorksAfterATroubleMarksTheMessageSent() throws Exception {
        Fixture f = fixture("Job Recover Ltd");
        String id = f.sendEmail(null);
        doThrow(new DeliveryException("PROVIDER_UNAVAILABLE", true))
                .doCallRealMethod()
                .when(emailSender)
                .send(any());

        sendMessageJob.send(f.tenant, UUID.fromString(id), 1);
        sendMessageJob.send(f.tenant, UUID.fromString(id), 2);

        assertThat(row(id)).containsEntry("status", "SENT");
    }

    @Test
    void aJobOfAnotherTenantNeverTouchesTheMessage() throws Exception {
        Fixture f = fixture("Job Tenant A Ltd");
        UUID other = testData.createTenant("Job Tenant B Ltd");
        String id = f.sendEmail(null);

        sendMessageJob.send(other, UUID.fromString(id), 1);
        sendMessageJob.send(f.tenant, UUID.randomUUID(), 1);

        verify(emailSender, never()).send(any());
        assertThat(row(id)).containsEntry("status", "QUEUED");
    }

    @Test
    void aQuoteThatIsGoneFailsTheMessageWithoutRetry() throws Exception {
        Fixture f = fixture("Job Gone Quote Ltd");
        String id = f.sendEmail(f.quoteId);
        jdbcClient
                .sql("update quotes set deleted_at = now() where id = ?")
                .param(UUID.fromString(f.quoteId))
                .update();

        sendMessageJob.send(f.tenant, UUID.fromString(id), 1);

        assertThat(row(id)).containsEntry("status", "FAILED").containsEntry("error_code", "QUOTE_UNAVAILABLE");
        verify(emailSender, never()).send(any());
    }

    private Map<String, Object> row(String id) {
        return jdbcClient
                .sql("select * from sent_messages where id = ?")
                .param(UUID.fromString(id))
                .query()
                .singleRow();
    }

    private long jobs(String messageId, String state) {
        return jdbcClient
                .sql("select count(*) from jobs.jobrunr_jobs where state = ? and jobasjson like ?")
                .params(state, "%" + messageId + "%")
                .query(Long.class)
                .single();
    }

    private Fixture fixture(String tenantName) throws Exception {
        UUID tenant = testData.createTenant(tenantName);
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", "021 555 1234");
        String leadId = records.lead(rep, "Deck", customerId);
        return new Fixture(tenant, rep, customerId, leadId, records.quote(rep, leadId));
    }

    private class Fixture {
        final UUID tenant;
        final Session rep;
        final String customerId;
        final String leadId;
        final String quoteId;

        Fixture(UUID tenant, Session rep, String customerId, String leadId, String quoteId) {
            this.tenant = tenant;
            this.rep = rep;
            this.customerId = customerId;
            this.leadId = leadId;
            this.quoteId = quoteId;
        }

        String sendEmail(String quote) throws Exception {
            String body = mockMvc.perform(rep.json(
                            post("/api/v1/messages/email"),
                            "{\"leadId\":\"" + leadId + "\",\"to\":\"aroha@example.co.nz\",\"subject\":\"Hello\","
                                    + "\"body\":\"Body\""
                                    + (quote == null ? "" : ",\"quoteId\":\"" + quote + "\"") + "}"))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            return JsonPath.read(body, "$.id");
        }

        String sendSms() throws Exception {
            String body = mockMvc.perform(rep.json(
                            post("/api/v1/messages/sms"),
                            "{\"customerId\":\"" + customerId + "\",\"to\":\"021 555 1234\",\"body\":\"On my way\"}"))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            return JsonPath.read(body, "$.id");
        }
    }
}
