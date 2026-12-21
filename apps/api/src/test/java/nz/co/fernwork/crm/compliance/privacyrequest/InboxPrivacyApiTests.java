package nz.co.fernwork.crm.compliance.privacyrequest;

import static nz.co.fernwork.crm.inbox.InboxTestMails.deliver;
import static nz.co.fernwork.crm.inbox.InboxTestMails.mail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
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

/** Privacy requests about a person also cover the mail they sent to the inbox (docs/domain-model.md). */
@IntegrationTest
class InboxPrivacyApiTests {

    private static final String EMAIL = "aroha@example.co.nz";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    private record World(UUID tenant, UUID otherTenant, Session admin, String customerId) {}

    @Test
    void anExportListsTheMailOfThePersonBySenderAndBySavedRecord() throws Exception {
        World world = world("Inbox Privacy Export Ltd");
        String requestId = request(world, "ACCESS");

        byte[] zip = mockMvc.perform(world.admin().as(get("/api/v1/privacy-requests/" + requestId + "/export")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        String json = dataJson(zip);
        List<String> subjects = JsonPath.read(json, "$.inboxMessages[*].subject");
        assertThat(subjects).containsExactlyInAnyOrder("By sender", "Saved to her");
        java.util.Map<String, Object> first = JsonPath.read(json, "$.inboxMessages[0]");
        assertThat(first.keySet()).doesNotContain("tenant_id", "version");
    }

    @Test
    void aCorrectionReplacesTheSenderEmailOnTheMailOfThePersonOnly() throws Exception {
        World world = world("Inbox Privacy Correct Ltd");
        String requestId = request(world, "CORRECTION");

        mockMvc.perform(world.admin()
                        .json(
                                post("/api/v1/privacy-requests/" + requestId + "/correction"),
                                "{\"name\":\"Aroha Jones\",\"email\":\"aroha.jones@example.co.nz\"}"))
                .andExpect(status().isOk());

        assertThat(count(world.tenant(), "from_email = 'aroha.jones@example.co.nz'"))
                .isEqualTo(1);
        assertThat(count(world.tenant(), "from_email = 'mere@example.co.nz'")).isEqualTo(1);
        assertThat(count(world.otherTenant(), "from_email = '" + EMAIL + "'")).isEqualTo(1);
    }

    @Test
    void aPurgeDeletesTheMailOfThePersonEvenWhenSavedAndLeavesOthersAlone() throws Exception {
        World world = world("Inbox Privacy Purge Ltd");
        String requestId = request(world, "PURGE");

        mockMvc.perform(world.admin()
                        .json(post("/api/v1/privacy-requests/" + requestId + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isOk());

        assertThat(count(world.tenant(), "true")).isEqualTo(1);
        assertThat(count(world.tenant(), "from_email = 'mere@example.co.nz'")).isEqualTo(1);
        assertThat(count(world.otherTenant(), "true")).isEqualTo(1);
        assertThat(jdbcClient
                        .sql("select count(*) from customers where tenant_id = ?")
                        .param(world.tenant())
                        .query(Long.class)
                        .single())
                .isZero();
    }

    /** Aroha with mail from her, mail from another address saved to her, mail of somebody else, and her mail elsewhere. */
    private World world(String tenantName) throws Exception {
        UUID tenant = testData.createTenant(tenantName);
        UUID otherTenant = testData.createTenant(tenantName + " Other");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session otherAdmin = testSessions.signInNewMember(otherTenant, "Admin");
        String customerId = new MessagingTestRecords(mockMvc).customer(admin, "Aroha Smith", EMAIL, null);
        String key = inboxKey(admin);

        deliver(mockMvc, mail(key, "AROHA@example.co.nz").subject("By sender"));
        deliver(mockMvc, mail(key, "partner@example.co.nz").subject("Saved to her"));
        deliver(mockMvc, mail(key, "mere@example.co.nz").subject("Somebody else"));
        deliver(mockMvc, mail(inboxKey(otherAdmin), EMAIL).subject("Other tenant"));
        String saved = idOf(admin, "Saved to her");
        mockMvc.perform(admin.json(post("/api/v1/inbox/" + saved + "/save"), "{\"customerId\":\"" + customerId + "\"}"))
                .andExpect(status().isOk());
        return new World(tenant, otherTenant, admin, customerId);
    }

    private String request(World world, String type) throws Exception {
        String body = mockMvc.perform(world.admin()
                        .json(
                                post("/api/v1/privacy-requests"),
                                "{\"type\":\"" + type + "\",\"customerId\":\"" + world.customerId() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String inboxKey(Session admin) throws Exception {
        String body = mockMvc.perform(admin.as(get("/api/v1/settings/inbox-address")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.key");
    }

    private String idOf(Session session, String subject) throws Exception {
        String body = mockMvc.perform(session.as(get("/api/v1/inbox?pageSize=100")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(body, "$.items[?(@.subject=='" + subject + "')].id");
        return ids.getFirst();
    }

    private long count(UUID tenant, String condition) {
        return jdbcClient
                .sql("select count(*) from inbox_messages where tenant_id = ? and " + condition)
                .param(tenant)
                .query(Long.class)
                .single();
    }

    private static String dataJson(byte[] zip) throws Exception {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (entry.getName().equals("data.json")) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        throw new IllegalStateException("No data.json in the export");
    }
}
