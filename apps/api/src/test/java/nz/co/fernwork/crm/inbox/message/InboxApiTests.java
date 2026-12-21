package nz.co.fernwork.crm.inbox.message;

import static nz.co.fernwork.crm.inbox.InboxTestMails.deliver;
import static nz.co.fernwork.crm.inbox.InboxTestMails.mail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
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

/** The member API of the inbox and the settings that go with it. */
@IntegrationTest
class InboxApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void theListIsNewestFirstWithFiltersAndOnlyASnippet() throws Exception {
        UUID tenant = testData.createTenant("Inbox List Ltd");
        Session admin = admin(tenant);
        String key = inboxKey(admin);
        new MessagingTestRecords(mockMvc).customer(admin, "Aroha Smith", "aroha@example.co.nz", null);
        deliver(
                mockMvc,
                mail(key, "stranger@example.com")
                        .subject("First")
                        .text("x".repeat(500))
                        .date("Mon, 14 Dec 2026 09:00:00 +1300"));
        deliver(mockMvc, mail(key, "AROHA@example.co.nz").subject("Second").date("Mon, 14 Dec 2026 10:00:00 +1300"));
        deliver(mockMvc, mail(key, "other@example.com").subject("Third").date("Mon, 14 Dec 2026 11:00:00 +1300"));

        mockMvc.perform(admin.as(get("/api/v1/inbox")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].subject").value("Third"))
                .andExpect(jsonPath("$.items[2].subject").value("First"))
                .andExpect(jsonPath("$.items[2].snippet").value("x".repeat(160)))
                .andExpect(jsonPath("$.items[2].body").doesNotExist())
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].savedTo").doesNotExist());
        mockMvc.perform(admin.as(get("/api/v1/inbox?filter=UNKNOWN")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[?(@.subject=='Second')]").isEmpty());
        mockMvc.perform(admin.as(get("/api/v1/inbox?pageSize=2&page=2")))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(admin.as(get("/api/v1/inbox?filter=BOGUS"))).andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/inbox?pageSize=101"))).andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/inbox?page=0"))).andExpect(status().isBadRequest());
    }

    @Test
    void openingAMessageShowsItWholeAndReadingIsSharedAndRepeatable() throws Exception {
        UUID tenant = testData.createTenant("Inbox Read Ltd");
        Session admin = admin(tenant);
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String key = inboxKey(admin);
        String customerId = new MessagingTestRecords(mockMvc).customer(rep, "Aroha Smith", "aroha@example.co.nz", null);
        deliver(mockMvc, mail(key, "aroha@example.co.nz").subject("Known").text("Full text here"));
        deliver(mockMvc, mail(key, "stranger@example.com").subject("Unknown"));
        String known = idOf(admin, "Known");
        String unknown = idOf(admin, "Unknown");

        mockMvc.perform(rep.as(get("/api/v1/inbox/summary")))
                .andExpect(jsonPath("$.unread").value(2));
        // Opening for reading does not mark it; the read call does
        mockMvc.perform(rep.as(get("/api/v1/inbox/" + known)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("Full text here"))
                .andExpect(jsonPath("$.read").value(false))
                .andExpect(jsonPath("$.sender.known").value(true))
                .andExpect(jsonPath("$.sender.customer.id").value(customerId))
                .andExpect(jsonPath("$.sender.customer.name").value("Aroha Smith"));
        mockMvc.perform(rep.as(get("/api/v1/inbox/" + unknown)))
                .andExpect(jsonPath("$.sender.known").value(false))
                .andExpect(jsonPath("$.sender.customer").doesNotExist())
                .andExpect(jsonPath("$.sender.leads.length()").value(0));

        mockMvc.perform(rep.as(post("/api/v1/inbox/" + known + "/read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
        String firstReadAt = readAt(known);
        mockMvc.perform(rep.as(post("/api/v1/inbox/" + known + "/read"))).andExpect(status().isOk());
        assertThat(readAt(known)).isEqualTo(firstReadAt);
        // Read for everybody who uses the inbox
        mockMvc.perform(admin.as(get("/api/v1/inbox/summary")))
                .andExpect(jsonPath("$.unread").value(1));
        mockMvc.perform(admin.as(get("/api/v1/inbox?filter=UNREAD")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].subject").value("Unknown"));
        mockMvc.perform(rep.as(get("/api/v1/inbox/" + UUID.randomUUID()))).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(post("/api/v1/inbox/" + UUID.randomUUID() + "/read")))
                .andExpect(status().isNotFound());
    }

    @Test
    void aSenderWhoIsAColleaguesCustomerIsKnownButNotOpenable() throws Exception {
        UUID tenant = testData.createTenant("Inbox Scope Ltd");
        Session owner = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(owner, "Private Person", "private@example.co.nz", null);
        records.lead(owner, "Private lead", customerId);
        deliver(mockMvc, mail(inboxKey(admin(tenant)), "private@example.co.nz").subject("Hi"));
        String id = idOf(colleague, "Hi");

        mockMvc.perform(colleague.as(get("/api/v1/inbox/" + id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sender.known").value(true))
                .andExpect(jsonPath("$.sender.customer").doesNotExist())
                .andExpect(jsonPath("$.sender.leads.length()").value(0))
                .andExpect(jsonPath("$.sender.projects.length()").value(0));
        mockMvc.perform(owner.as(get("/api/v1/inbox/" + id)))
                .andExpect(jsonPath("$.sender.customer.id").value(customerId))
                .andExpect(jsonPath("$.sender.leads.length()").value(1));
        // The colleague cannot save it to a record they cannot open
        mockMvc.perform(colleague.json(
                        post("/api/v1/inbox/" + id + "/save"), "{\"customerId\":\"" + customerId + "\"}"))
                .andExpect(status().isNotFound());
        assertThat(savedRows(tenant)).isZero();
        // The mail is on their side of the list as unknown
        mockMvc.perform(colleague.as(get("/api/v1/inbox?filter=UNKNOWN")))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void savingMakesAnEmailActivityDatedWhenItArrivedAndOnlyOnce() throws Exception {
        UUID tenant = testData.createTenant("Inbox Save Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", null);
        String leadId = records.lead(rep, "Deck", customerId);
        deliver(
                mockMvc,
                mail(inboxKey(admin(tenant)), "aroha@example.co.nz")
                        .subject("Deck question")
                        .text("When can you start?")
                        .date("Mon, 14 Dec 2026 10:00:00 +1300"));
        String id = idOf(rep, "Deck question");

        mockMvc.perform(rep.json(post("/api/v1/inbox/" + id + "/save"), "{\"leadId\":\"" + leadId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.savedTo.customerId").value(customerId))
                .andExpect(jsonPath("$.savedTo.leadId").value(leadId))
                .andExpect(jsonPath("$.savedTo.projectId").doesNotExist());
        var activity = jdbcClient
                .sql("select a.type, a.content, a.occurred_at = '2026-12-13T21:00:00Z'::timestamptz, a.lead_id"
                        + " from activities a join inbox_messages m on m.activity_id = a.id where m.id = ?")
                .param(UUID.fromString(id))
                .query((rs, n) ->
                        new Object[] {rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getObject(4, UUID.class)})
                .single();
        assertThat(activity[0]).isEqualTo("EMAIL");
        assertThat((String) activity[1]).contains("Deck question").contains("When can you start?");
        assertThat(activity[2]).isEqualTo(true);
        assertThat(activity[3]).isEqualTo(UUID.fromString(leadId));
        assertThat(jdbcClient
                        .sql("select saved_by_id from inbox_messages where id = ?")
                        .param(UUID.fromString(id))
                        .query(UUID.class)
                        .single())
                .isEqualTo(rep.userId());

        mockMvc.perform(rep.json(post("/api/v1/inbox/" + id + "/save"), "{\"customerId\":\"" + customerId + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(jdbcClient
                        .sql("select count(*) from activities where tenant_id = ? and type = 'EMAIL'")
                        .param(tenant)
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void savingNeedsExactlyOneExistingRecord() throws Exception {
        UUID tenant = testData.createTenant("Inbox Save Rules Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", null);
        String leadId = records.lead(rep, "Deck", customerId);
        deliver(mockMvc, mail(inboxKey(admin(tenant)), "a@example.com").subject("Rules"));
        String id = idOf(rep, "Rules");
        String save = "/api/v1/inbox/" + id + "/save";

        mockMvc.perform(rep.json(post(save), "{}")).andExpect(status().isBadRequest());
        mockMvc.perform(rep.json(post(save), "{\"customerId\":\"" + customerId + "\",\"leadId\":\"" + leadId + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.json(post(save), "{\"customerId\":\"not-a-uuid\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(rep.json(post(save), "{\"customerId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(rep.json(post(save), "{\"leadId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(rep.json(post(save), "{\"projectId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(rep.json(
                        post("/api/v1/inbox/" + UUID.randomUUID() + "/save"),
                        "{\"customerId\":\"" + customerId + "\"}"))
                .andExpect(status().isNotFound());
        assertThat(savedRows(tenant)).isZero();
    }

    @Test
    void aDeletedMessageDisappearsAndCannotBeDeletedAgain() throws Exception {
        UUID tenant = testData.createTenant("Inbox Delete Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String key = inboxKey(admin(tenant));
        deliver(mockMvc, mail(key, "a@example.com").subject("Spam"));
        deliver(mockMvc, mail(key, "b@example.com").subject("Keep"));
        String id = idOf(rep, "Spam");

        mockMvc.perform(rep.as(delete("/api/v1/inbox/" + id))).andExpect(status().isNoContent());

        mockMvc.perform(rep.as(get("/api/v1/inbox")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].subject").value("Keep"));
        mockMvc.perform(rep.as(get("/api/v1/inbox/summary")))
                .andExpect(jsonPath("$.unread").value(1));
        mockMvc.perform(rep.as(get("/api/v1/inbox/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(delete("/api/v1/inbox/" + id))).andExpect(status().isNotFound());
        assertThat(jdbcClient
                        .sql("select deleted_at is not null from inbox_messages where id = ?")
                        .param(UUID.fromString(id))
                        .query(Boolean.class)
                        .single())
                .isTrue();
    }

    @Test
    void onlyRolesWithTheSwitchOrAdminsUseTheInboxAndSignedOutIsRefused() throws Exception {
        UUID tenant = testData.createTenant("Inbox Switch Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = admin(tenant);
        deliver(mockMvc, mail(inboxKey(admin), "a@example.com").subject("Hi"));
        String id = idOf(rep, "Hi");
        jdbcClient
                .sql("update roles set can_use_inbox = false where tenant_id = ? and name = 'Sales rep'")
                .param(tenant)
                .update();

        mockMvc.perform(rep.as(get("/api/v1/inbox"))).andExpect(status().isForbidden());
        mockMvc.perform(rep.as(get("/api/v1/inbox/summary"))).andExpect(status().isForbidden());
        mockMvc.perform(rep.as(get("/api/v1/inbox/" + id))).andExpect(status().isForbidden());
        mockMvc.perform(rep.as(post("/api/v1/inbox/" + id + "/read"))).andExpect(status().isForbidden());
        mockMvc.perform(rep.json(
                        post("/api/v1/inbox/" + id + "/save"), "{\"customerId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(rep.as(delete("/api/v1/inbox/" + id))).andExpect(status().isForbidden());
        mockMvc.perform(rep.as(get("/api/v1/session")))
                .andExpect(jsonPath("$.currentTenant.role.canUseInbox").value(false));
        // Admins use it whatever the switch says
        mockMvc.perform(admin.as(get("/api/v1/inbox"))).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/inbox")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/inbox/summary")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/inbox/" + id)).andExpect(status().isUnauthorized());
    }

    @Test
    void tenantsNeverSeeEachOthersMailAndAnInboxKeyMailLandsOnlyInItsOwnTenant() throws Exception {
        UUID tenantA = testData.createTenant("Inbox Tenant A Ltd");
        UUID tenantB = testData.createTenant("Inbox Tenant B Ltd");
        Session adminA = admin(tenantA);
        Session adminB = admin(tenantB);
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerB = records.customer(adminB, "B Person", "bperson@example.co.nz", null);
        deliver(mockMvc, mail(inboxKey(adminA), "a@example.com").subject("Only A"));
        deliver(mockMvc, mail(inboxKey(adminB), "b@example.com").subject("Only B"));
        String idA = idOf(adminA, "Only A");

        mockMvc.perform(adminB.as(get("/api/v1/inbox")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].subject").value("Only B"));
        mockMvc.perform(adminB.as(get("/api/v1/inbox/summary")))
                .andExpect(jsonPath("$.unread").value(1));
        mockMvc.perform(adminB.as(get("/api/v1/inbox/" + idA))).andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(post("/api/v1/inbox/" + idA + "/read"))).andExpect(status().isNotFound());
        mockMvc.perform(adminB.json(post("/api/v1/inbox/" + idA + "/save"), "{\"customerId\":\"" + customerB + "\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(delete("/api/v1/inbox/" + idA))).andExpect(status().isNotFound());
        // A cannot save its mail to B's customer either
        mockMvc.perform(adminA.json(post("/api/v1/inbox/" + idA + "/save"), "{\"customerId\":\"" + customerB + "\"}"))
                .andExpect(status().isNotFound());
        assertThat(savedRows(tenantA)).isZero();
        mockMvc.perform(adminA.as(get("/api/v1/inbox/" + idA))).andExpect(status().isOk());
        assertThat(jdbcClient
                        .sql("select count(*) from inbox_messages where tenant_id = ? and subject = 'Only B'")
                        .param(tenantA)
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void theInboxAddressIsReplacedAndTheOldOneStopsWorking() throws Exception {
        UUID tenant = testData.createTenant("Inbox Address Ltd");
        Session admin = admin(tenant);
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String oldKey = inboxKey(admin);

        mockMvc.perform(admin.as(get("/api/v1/settings/inbox-address")))
                .andExpect(jsonPath("$.key").value(oldKey))
                .andExpect(jsonPath("$.inboundDomain").value("inbound.test.crm"));
        assertThat(oldKey).matches("[0-9a-f]{32}");

        String body = mockMvc.perform(admin.as(post("/api/v1/settings/inbox-address/replace")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String newKey = JsonPath.read(body, "$.key");
        assertThat(newKey).matches("[0-9a-f]{32}").isNotEqualTo(oldKey);
        assertThat(inboxKey(admin)).isEqualTo(newKey);

        deliver(mockMvc, mail(oldKey, "a@example.com").subject("Old")).andExpect(status().isOk());
        deliver(mockMvc, mail(newKey, "a@example.com").subject("New")).andExpect(status().isOk());
        mockMvc.perform(admin.as(get("/api/v1/inbox")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].subject").value("New"));

        // Settings managers only
        jdbcClient
                .sql("update roles set can_manage_settings = false where tenant_id = ? and name = 'Sales rep'")
                .param(tenant)
                .update();
        mockMvc.perform(rep.as(get("/api/v1/settings/inbox-address"))).andExpect(status().isForbidden());
        mockMvc.perform(rep.as(post("/api/v1/settings/inbox-address/replace"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/settings/inbox-address")).andExpect(status().isUnauthorized());
    }

    @Test
    void aLeadSourceHasAMailKeyOnlyWhenItIsAPlatformAndRegeneratingChangesBothKeys() throws Exception {
        UUID tenant = testData.createTenant("Inbox Source Ltd");
        Session admin = admin(tenant);
        String platform = source(admin, "Platform one", "PLATFORM");
        String website = source(admin, "Website one", "WEBSITE");
        String manual = source(admin, "Manual one", "MANUAL");

        String before = sourceJson(admin, platform);
        assertThat((String) JsonPath.read(before, "$.intakeMailKey")).matches("[0-9a-f]{32}");
        assertThat(sourceJson(admin, website)).doesNotContain("intakeMailKey");
        assertThat(sourceJson(admin, manual)).doesNotContain("intakeMailKey");

        String after = mockMvc.perform(
                        admin.json(post("/api/v1/lead-sources/" + platform + "/intake-key"), "{\"version\":0}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat((String) JsonPath.read(after, "$.intakeMailKey"))
                .isNotEqualTo(JsonPath.read(before, "$.intakeMailKey"));
        assertThat((String) JsonPath.read(after, "$.intakeKey")).isNotEqualTo(JsonPath.read(before, "$.intakeKey"));
        // The old mail address no longer reaches the source
        deliver(
                mockMvc,
                mail(JsonPath.read(before, "$.intakeMailKey"), "a@example.com").name("Old"));
        deliver(
                mockMvc,
                mail(JsonPath.read(after, "$.intakeMailKey"), "a@example.com").name("New"));
        mockMvc.perform(admin.as(get("/api/v1/pool")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("New"));
        // Only settings managers see the mail key
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        mockMvc.perform(rep.as(get("/api/v1/lead-sources?pageSize=100")))
                .andExpect(jsonPath("$.items[?(@.id=='" + platform + "')].intakeMailKey")
                        .isEmpty());
    }

    private String source(Session admin, String name, String kind) throws Exception {
        String body = mockMvc.perform(admin.json(
                        post("/api/v1/lead-sources"),
                        "{\"name\":\"" + name + "\",\"kind\":\"" + kind + "\",\"thirdParty\":false}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String sourceJson(Session admin, String id) throws Exception {
        String body = mockMvc.perform(admin.as(get("/api/v1/lead-sources?pageSize=100")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Object> items = JsonPath.read(body, "$.items[?(@.id=='" + id + "')]");
        return JsonPath.parse(items.getFirst()).jsonString();
    }

    private Session admin(UUID tenant) throws Exception {
        return testSessions.signInNewMember(tenant, "Admin");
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
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(body, "$.items[?(@.subject=='" + subject + "')].id");
        return ids.getFirst();
    }

    private String readAt(String id) {
        return jdbcClient
                .sql("select read_at::text from inbox_messages where id = ?")
                .param(UUID.fromString(id))
                .query(String.class)
                .single();
    }

    private long savedRows(UUID tenant) {
        return jdbcClient
                .sql("select count(*) from inbox_messages where tenant_id = ? and saved_at is not null")
                .param(tenant)
                .query(Long.class)
                .single();
    }
}
