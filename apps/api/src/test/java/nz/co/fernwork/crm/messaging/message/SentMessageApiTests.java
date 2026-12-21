package nz.co.fernwork.crm.messaging.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import nz.co.fernwork.crm.messaging.MessagingTestRecords;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class SentMessageApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void anEmailIsSavedAsAnActivityAndAQueuedMessageAndListedOnItsRecord() throws Exception {
        UUID tenant = testData.createTenant("Send Email Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", "021 555 1234");
        String leadId = records.lead(rep, "Deck", customerId);

        mockMvc.perform(rep.as(get("/api/v1/messages/context?customerId=" + customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("aroha@example.co.nz"))
                .andExpect(jsonPath("$.phone").exists());
        email(rep, "customerId", customerId, "aroha@example.co.nz", " Your quote ", " Kia ora ", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channel").value("EMAIL"))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.to").value("aroha@example.co.nz"))
                .andExpect(jsonPath("$.subject").value("Your quote"))
                .andExpect(jsonPath("$.body").value("Kia ora"))
                .andExpect(jsonPath("$.sender.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.sentAt").doesNotExist());
        email(rep, "leadId", leadId, "aroha@example.co.nz", "About the deck", "Hello", null)
                .andExpect(status().isCreated());

        assertThat(count("select count(*) from activities where tenant_id = ? and type = 'EMAIL'", tenant))
                .isEqualTo(2);
        assertThat(jdbcClient
                        .sql(
                                "select content from activities where tenant_id = ? and lead_id is null and type = 'EMAIL'")
                        .param(tenant)
                        .query(String.class)
                        .single())
                .isEqualTo("Your quote\n\nKia ora");
        assertThat(count("select count(*) from sent_messages where tenant_id = ? and status = 'QUEUED'", tenant))
                .isEqualTo(2);
        // The customer's own list holds only what was sent from the customer, the lead's list what was sent there
        mockMvc.perform(rep.as(get("/api/v1/messages?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].subject").value("Your quote"));
        mockMvc.perform(rep.as(get("/api/v1/messages?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].subject").value("About the deck"));
        mockMvc.perform(rep.as(get("/api/v1/messages?leadId=" + leadId + "&pageSize=101")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anSmsGoesToTheNumberInInternationalForm() throws Exception {
        UUID tenant = testData.createTenant("Send Sms Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", null, "021 555 1234");

        sms(rep, "customerId", customerId, " 021 555 1234 ", " On my way ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channel").value("SMS"))
                .andExpect(jsonPath("$.to").value("+64215551234"))
                .andExpect(jsonPath("$.body").value("On my way"))
                .andExpect(jsonPath("$.subject").doesNotExist())
                .andExpect(jsonPath("$.status").value("QUEUED"));

        assertThat(count("select count(*) from activities where tenant_id = ? and type = 'SMS'", tenant))
                .isEqualTo(1);
    }

    @Test
    void invalidMessagesAreRefusedAndNothingIsSaved() throws Exception {
        UUID tenant = testData.createTenant("Send Invalid Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", null, null);
        String leadId = records.lead(rep, "Deck", customerId);

        for (String[] bad : new String[][] {
            {"not-an-email", "S", "B"},
            {"a b@example.com", "S", "B"},
            {"a@example.com, b@example.com", "S", "B"},
            {"", "S", "B"},
            {"a@example.com", " ", "B"},
            {"a@example.com", "Line\\nbreak", "B"},
            {"a@example.com", "x".repeat(301), "B"},
            {"a@example.com", "S", " "},
            {"a@example.com", "S", "x".repeat(5001)},
        }) {
            email(rep, "customerId", customerId, bad[0], bad[1], bad[2], null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        for (String[] bad : new String[][] {
            {"call me", "B"}, {"", "B"}, {"12345", "B"}, {"021 555 1234", " "}, {"021 555 1234", "x".repeat(1001)},
        }) {
            sms(rep, "customerId", customerId, bad[0], bad[1])
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        // Exactly one record is needed
        mockMvc.perform(rep.json(post("/api/v1/messages/sms"), "{\"to\":\"021 555 1234\",\"body\":\"Hi\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.json(
                        post("/api/v1/messages/sms"),
                        "{\"customerId\":\"" + customerId + "\",\"leadId\":\"" + leadId
                                + "\",\"to\":\"021 555 1234\",\"body\":\"Hi\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/messages"))).andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/messages/context"))).andExpect(status().isBadRequest());
        // An unknown quote or record
        email(
                        rep,
                        "customerId",
                        customerId,
                        "a@example.com",
                        "S",
                        "B",
                        UUID.randomUUID().toString())
                .andExpect(status().isNotFound());
        email(rep, "customerId", UUID.randomUUID().toString(), "a@example.com", "S", "B", null)
                .andExpect(status().isNotFound());

        assertThat(count("select count(*) from sent_messages where tenant_id = ?", tenant))
                .isZero();
        assertThat(count("select count(*) from activities where tenant_id = ? and type in ('EMAIL', 'SMS')", tenant))
                .isZero();
    }

    @Test
    void aMemberWhoCannotOpenTheRecordCannotSendFromItOrReadItsMessages() throws Exception {
        UUID tenant = testData.createTenant("Send Scope Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", "021 555 1234");
        String leadId = records.lead(rep, "Deck", customerId);
        email(rep, "leadId", leadId, "aroha@example.co.nz", "S", "B", null).andExpect(status().isCreated());

        for (String record : new String[] {"customerId=" + customerId, "leadId=" + leadId}) {
            mockMvc.perform(colleague.as(get("/api/v1/messages?" + record)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
            mockMvc.perform(colleague.as(get("/api/v1/messages/context?" + record)))
                    .andExpect(status().isNotFound());
        }
        email(colleague, "customerId", customerId, "aroha@example.co.nz", "S", "B", null)
                .andExpect(status().isNotFound());
        email(colleague, "leadId", leadId, "aroha@example.co.nz", "S", "B", null)
                .andExpect(status().isNotFound());
        sms(colleague, "leadId", leadId, "021 555 1234", "Hi").andExpect(status().isNotFound());
        // An admin reaches everything in the tenant
        mockMvc.perform(admin.as(get("/api/v1/messages?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1));
        assertThat(count("select count(*) from sent_messages where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    @Test
    void aBusinessCanSendOnlyAFixedNumberOfSmsInADay() throws Exception {
        UUID tenant = testData.createTenant("Send Limit Ltd");
        UUID other = testData.createTenant("Send Limit Other Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session stranger = testSessions.signInNewMember(other, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", null, null);
        String strangerCustomer = records.customer(stranger, "Other Customer", null, null);

        // application-test.yml sets the limit to 5
        for (int i = 0; i < 5; i++) {
            sms(rep, "customerId", customerId, "021 555 1234", "Message " + i).andExpect(status().isCreated());
        }
        sms(rep, "customerId", customerId, "021 555 1234", "One too many")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        // Email is not counted, and another business has its own count
        email(rep, "customerId", customerId, "a@example.com", "S", "B", null).andExpect(status().isCreated());
        sms(stranger, "customerId", strangerCustomer, "021 555 1234", "Hi").andExpect(status().isCreated());
        // A message older than 24 hours no longer counts
        jdbcClient
                .sql("update sent_messages set created_at = now() - interval '25 hours' where id ="
                        + " (select id from sent_messages where tenant_id = ? and channel = 'SMS' limit 1)")
                .param(tenant)
                .update();
        sms(rep, "customerId", customerId, "021 555 1234", "Fits again").andExpect(status().isCreated());
        sms(rep, "customerId", customerId, "021 555 1234", "Full again").andExpect(status().isTooManyRequests());
        assertThat(count("select count(*) from activities where tenant_id = ? and type = 'SMS'", tenant))
                .isEqualTo(6);
    }

    @Test
    void aQuoteCanBeAttachedOnlyWhenItBelongsToTheRecordTheMessageIsFor() throws Exception {
        UUID tenant = testData.createTenant("Send Quote Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", null);
        String otherCustomer = records.customer(rep, "Mere Walker", "mere@example.co.nz", null);
        String leadA = records.lead(rep, "Deck", customerId);
        String leadB = records.lead(rep, "Fence", customerId);
        String quoteA = records.quote(rep, leadA);
        String quoteB = records.quote(rep, leadB);

        email(rep, "leadId", leadA, "aroha@example.co.nz", "Quote", "See attached", quoteA)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quoteId").value(quoteA));
        // From the customer page any quote of the customer may go
        email(rep, "customerId", customerId, "aroha@example.co.nz", "Quote", "See attached", quoteB)
                .andExpect(status().isCreated());
        // A quote of another lead, or of another customer, is refused
        email(rep, "leadId", leadA, "aroha@example.co.nz", "Quote", "Wrong", quoteB)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        email(rep, "customerId", otherCustomer, "mere@example.co.nz", "Quote", "Wrong", quoteA)
                .andExpect(status().isBadRequest());
        assertThat(count("select count(*) from sent_messages where tenant_id = ?", tenant))
                .isEqualTo(2);
    }

    @Test
    void tenantsNeverSendFromOrReadEachOthersRecords() throws Exception {
        UUID tenantA = testData.createTenant("Send Tenant A Ltd");
        UUID tenantB = testData.createTenant("Send Tenant B Ltd");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerA = records.customer(adminA, "Only A", "a@example.co.nz", "021 555 1111");
        String leadA = records.lead(adminA, "Deck A", customerA);
        String quoteA = records.quote(adminA, leadA);
        String customerB = records.customer(adminB, "Only B", "b@example.co.nz", "021 555 2222");
        email(adminA, "leadId", leadA, "a@example.co.nz", "Secret", "For A", null)
                .andExpect(status().isCreated());

        email(adminB, "customerId", customerA, "a@example.co.nz", "S", "B", null)
                .andExpect(status().isNotFound());
        email(adminB, "leadId", leadA, "a@example.co.nz", "S", "B", null).andExpect(status().isNotFound());
        sms(adminB, "customerId", customerA, "021 555 1111", "Hi").andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(get("/api/v1/messages?leadId=" + leadA))).andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(get("/api/v1/messages?customerId=" + customerA)))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(get("/api/v1/messages/context?customerId=" + customerA)))
                .andExpect(status().isNotFound());
        // A's quote cannot be attached to B's customer
        email(adminB, "customerId", customerB, "b@example.co.nz", "S", "B", quoteA)
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(get("/api/v1/messages?customerId=" + customerB)))
                .andExpect(jsonPath("$.total").value(0));
        assertThat(count("select count(*) from sent_messages where tenant_id = ?", tenantB))
                .isZero();
        assertThat(count("select count(*) from sent_messages where tenant_id = ?", tenantA))
                .isEqualTo(1);
    }

    private ResultActions email(
            Session session, String recordKey, String recordId, String to, String subject, String body, String quoteId)
            throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/messages/email"),
                "{\"" + recordKey + "\":\"" + recordId + "\",\"to\":\"" + to + "\",\"subject\":\"" + subject
                        + "\",\"body\":\"" + body + "\""
                        + (quoteId == null ? "" : ",\"quoteId\":\"" + quoteId + "\"") + "}"));
    }

    private ResultActions sms(Session session, String recordKey, String recordId, String to, String body)
            throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/messages/sms"),
                "{\"" + recordKey + "\":\"" + recordId + "\",\"to\":\"" + to + "\",\"body\":\"" + body + "\"}"));
    }

    private long count(String sql, UUID tenant) {
        return jdbcClient.sql(sql).param(tenant).query(Long.class).single();
    }
}
