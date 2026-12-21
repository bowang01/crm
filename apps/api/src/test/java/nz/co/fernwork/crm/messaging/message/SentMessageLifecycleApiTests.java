package nz.co.fernwork.crm.messaging.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipInputStream;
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

/** What happens to sent messages when their lead is won and when their customer's data is exported or purged. */
@IntegrationTest
class SentMessageLifecycleApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void winningALeadLinksItsMessagesToTheProjectWhoeverSentThem() throws Exception {
        UUID tenant = testData.createTenant("Win Messages Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", "021 555 1234");
        String leadId = records.lead(rep, "Deck", customerId);
        String otherLead = records.lead(rep, "Fence", customerId);
        send(rep, "email", "leadId", leadId, "\"to\":\"aroha@example.co.nz\",\"subject\":\"S\",\"body\":\"From rep\"");
        send(admin, "sms", "leadId", leadId, "\"to\":\"021 555 1234\",\"body\":\"From admin\"");
        send(rep, "email", "leadId", otherLead, "\"to\":\"aroha@example.co.nz\",\"subject\":\"S\",\"body\":\"Other\"");
        send(
                rep,
                "email",
                "customerId",
                customerId,
                "\"to\":\"aroha@example.co.nz\",\"subject\":\"S\",\"body\":\"Own\"");

        mockMvc.perform(rep.as(get("/api/v1/messages?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(2));
        records.win(rep, leadId, "4800", leadVersion(rep, leadId)).andExpect(status().isOk());
        String projectId = jdbcClient
                .sql("select id from projects where tenant_id = ? and lead_id = ?")
                .params(tenant, UUID.fromString(leadId))
                .query(UUID.class)
                .single()
                .toString();

        mockMvc.perform(rep.as(get("/api/v1/messages?projectId=" + projectId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
        // They stay on the lead too; the other lead and the customer's own message are not moved
        mockMvc.perform(rep.as(get("/api/v1/messages?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(rep.as(get("/api/v1/messages?leadId=" + otherLead)))
                .andExpect(jsonPath("$.total").value(1));
        mockMvc.perform(rep.as(get("/api/v1/messages?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1));
        assertThat(jdbcClient
                        .sql("select count(*) from sent_messages where tenant_id = ? and project_id is not null")
                        .param(tenant)
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
        // A message sent from the project afterwards is listed with them
        send(
                rep,
                "email",
                "projectId",
                projectId,
                "\"to\":\"aroha@example.co.nz\",\"subject\":\"S\",\"body\":\"Later\"");
        mockMvc.perform(rep.as(get("/api/v1/messages?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void anExportHoldsTheMessagesAndAPurgeDeletesThemWithoutBreakingOnTheirActivities() throws Exception {
        UUID tenant = testData.createTenant("Privacy Messages Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(admin, "Aroha Smith", "aroha@example.co.nz", "021 555 1234");
        String leadId = records.lead(admin, "Deck", customerId);
        String quoteId = records.quote(admin, leadId);
        String other = records.customer(admin, "Mere Walker", "mere@example.co.nz", "021 555 9999");
        send(
                admin,
                "email",
                "leadId",
                leadId,
                "\"to\":\"aroha@example.co.nz\",\"subject\":\"Your quote\",\"body\":\"Secret text\",\"quoteId\":\""
                        + quoteId + "\"");
        send(admin, "sms", "customerId", customerId, "\"to\":\"021 555 1234\",\"body\":\"On my way\"");
        send(admin, "email", "customerId", other, "\"to\":\"mere@example.co.nz\",\"subject\":\"Hi\",\"body\":\"Mere\"");
        String access = privacyRequest(admin, "ACCESS", customerId);

        byte[] zip = mockMvc.perform(admin.as(get("/api/v1/privacy-requests/" + access + "/export")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        String json = dataJson(zip);
        assertThat((List<?>) JsonPath.read(json, "$.sentMessages")).hasSize(2);
        assertThat(json).contains("Secret text", "On my way").doesNotContain("reply_token", "Mere");

        String purge = privacyRequest(admin, "PURGE", customerId);
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + purge + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().is2xxSuccessful());

        assertThat(count(
                        "select count(*) from sent_messages where tenant_id = ? and customer_id = ?",
                        tenant,
                        customerId))
                .isZero();
        assertThat(count("select count(*) from activities where tenant_id = ? and customer_id = ?", tenant, customerId))
                .isZero();
        assertThat(count("select count(*) from customers where tenant_id = ? and id = ?", tenant, customerId))
                .isZero();
        // Another customer's messages are untouched
        assertThat(count("select count(*) from sent_messages where tenant_id = ? and customer_id = ?", tenant, other))
                .isEqualTo(1);
    }

    private ResultActions send(Session session, String channel, String recordKey, String recordId, String fields)
            throws Exception {
        return mockMvc.perform(session.json(
                        post("/api/v1/messages/" + channel),
                        "{\"" + recordKey + "\":\"" + recordId + "\"," + fields + "}"))
                .andExpect(status().isCreated());
    }

    private int leadVersion(Session session, String leadId) throws Exception {
        String body = mockMvc.perform(session.as(get("/api/v1/leads/" + leadId)))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.version");
    }

    private String privacyRequest(Session session, String type, String customerId) throws Exception {
        return MessagingTestRecords.createdId(mockMvc.perform(session.json(
                post("/api/v1/privacy-requests"),
                "{\"type\":\"" + type + "\",\"customerId\":\"" + customerId + "\"}")));
    }

    private static String dataJson(byte[] zip) throws Exception {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            while (in.getNextEntry() != null) {
                // The only entry named data.json holds the data
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        throw new IllegalStateException("The export has no entries");
    }

    private long count(String sql, UUID tenant, String id) {
        return jdbcClient
                .sql(sql)
                .params(tenant, UUID.fromString(id))
                .query(Long.class)
                .single();
    }
}
