package nz.co.fernwork.crm.activities.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class ActivityApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void activitiesAreLoggedAndListedOnACustomerALeadAndAProject() throws Exception {
        UUID tenant = testData.createTenant("Activity Records Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);

        String onCustomer = createdId(log(rep, "customerId", customerId, "CALL", "Rang the customer", null));
        String onLead = createdId(log(rep, "leadId", leadId, "VISIT", "Looked at the site", null));
        String onProject = createdId(log(rep, "projectId", projectId, "NOTE", "Started work", null));

        // The customer's own list holds only the rows with no lead or project
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onCustomer))
                .andExpect(jsonPath("$.items[0].customerId").value(customerId))
                .andExpect(jsonPath("$.items[0].leadId").doesNotExist())
                .andExpect(jsonPath("$.items[0].projectId").doesNotExist())
                .andExpect(jsonPath("$.items[0].owner.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.items[0].canEdit").value(true))
                .andExpect(jsonPath("$.items[0].version").value(0));
        mockMvc.perform(rep.as(get("/api/v1/activities?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onLead))
                .andExpect(jsonPath("$.items[0].customerId").value(customerId))
                .andExpect(jsonPath("$.items[0].leadId").value(leadId))
                .andExpect(jsonPath("$.items[0].type").value("VISIT"));
        mockMvc.perform(rep.as(get("/api/v1/activities?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onProject))
                .andExpect(jsonPath("$.items[0].projectId").value(projectId));
    }

    @Test
    void theListIsNewestFirstAndPaged() throws Exception {
        UUID tenant = testData.createTenant("Activity Order Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Kiri Tane");
        log(rep, "customerId", customerId, "CALL", "first", "2026-01-01T00:00:00Z")
                .andExpect(status().isCreated());
        log(rep, "customerId", customerId, "CALL", "third", "2026-03-01T00:00:00Z")
                .andExpect(status().isCreated());
        log(rep, "customerId", customerId, "CALL", "second", "2026-02-01T00:00:00Z")
                .andExpect(status().isCreated());

        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].content").value("third"))
                .andExpect(jsonPath("$.items[1].content").value("second"))
                .andExpect(jsonPath("$.items[2].content").value("first"));
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId + "&page=2&pageSize=2")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].content").value("first"));
    }

    @Test
    void exactlyOneRecordMustBeGivenAndTheInputIsChecked() throws Exception {
        UUID tenant = testData.createTenant("Activity Invalid Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Hemi Ngata");
        String leadId = lead(rep, "Deck", customerId);

        // None, or two, of the three ids
        mockMvc.perform(rep.json(post("/api/v1/activities"), "{\"type\":\"NOTE\",\"content\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(rep.json(
                        post("/api/v1/activities"),
                        "{\"customerId\":\"" + customerId + "\",\"leadId\":\"" + leadId
                                + "\",\"type\":\"NOTE\",\"content\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(rep.as(get("/api/v1/activities")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId + "&leadId=" + leadId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        // Blank and over-long content, an unknown type, a time in the future
        log(rep, "customerId", customerId, "NOTE", "   ", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        log(rep, "customerId", customerId, "NOTE", "x".repeat(10001), null).andExpect(status().isBadRequest());
        log(rep, "customerId", customerId, "FAX", "x", null).andExpect(status().isBadRequest());
        log(rep, "customerId", customerId, "NOTE", "x", "2099-01-01T00:00:00Z")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        // The longest content is fine
        log(rep, "customerId", customerId, "NOTE", "x".repeat(10000), null).andExpect(status().isCreated());
        // Paging limits
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId + "&page=0")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId + "&pageSize=101")))
                .andExpect(status().isBadRequest());
        // Nothing was saved by the refused ones
        assertThat(count("select count(*) from activities where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    @Test
    void aRepWithOwnScopeCannotUseTheRecordsOfAColleague() throws Exception {
        UUID tenant = testData.createTenant("Activity Scope Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);
        String onLead = createdId(log(rep, "leadId", leadId, "NOTE", "Private", null));

        for (String[] record :
                List.of(new String[] {"customerId", customerId}, new String[] {"leadId", leadId}, new String[] {
                    "projectId", projectId
                })) {
            mockMvc.perform(colleague.as(get("/api/v1/activities?" + record[0] + "=" + record[1])))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
            log(colleague, record[0], record[1], "NOTE", "Sneaky", null).andExpect(status().isNotFound());
        }
        // The row follows its lead: the colleague cannot change it either
        update(colleague, onLead, "NOTE", "Mine", "2026-01-01T00:00:00Z", 0).andExpect(status().isNotFound());
        mockMvc.perform(colleague.as(delete("/api/v1/activities/" + onLead))).andExpect(status().isNotFound());
        // Admin reaches all
        mockMvc.perform(admin.as(get("/api/v1/activities?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1));
        assertThat(count("select count(*) from activities where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    @Test
    void onlyTheWriterOrAnAdminChangesOrDeletesAnActivity() throws Exception {
        UUID tenant = testData.createTenant("Activity Edit Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Mere Walker");
        // The admin writes on the customer of the rep; the rep may open it but did not write it
        String byAdmin = createdId(log(admin, "customerId", customerId, "CALL", "Admin call", null));
        String byRep = createdId(log(rep, "customerId", customerId, "CALL", "Rep call", null));

        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(2));
        update(rep, byAdmin, "NOTE", "Changed", "2026-01-01T00:00:00Z", 0).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(delete("/api/v1/activities/" + byAdmin))).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(jsonPath("$.items[?(@.id == '" + byAdmin + "')].canEdit")
                        .value(contains(false)))
                .andExpect(
                        jsonPath("$.items[?(@.id == '" + byRep + "')].canEdit").value(contains(true)));

        // The writer edits their own; an admin edits anybody's
        update(rep, byRep, " EMAIL ".strip(), " Rep email ", "2026-01-01T00:00:00Z", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("EMAIL"))
                .andExpect(jsonPath("$.content").value("Rep email"))
                .andExpect(jsonPath("$.occurredAt").value("2026-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.version").value(1));
        update(admin, byRep, "SMS", "Admin fixed", "2026-01-02T00:00:00Z", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Admin fixed"));
        // A stale version, blank content and a future time are refused
        update(rep, byRep, "SMS", "Late", "2026-01-02T00:00:00Z", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        update(rep, byRep, "SMS", " ", "2026-01-02T00:00:00Z", 2)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        update(rep, byRep, "SMS", "Future", "2099-01-01T00:00:00Z", 2)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        update(rep, UUID.randomUUID().toString(), "SMS", "Nobody", "2026-01-02T00:00:00Z", 0)
                .andExpect(status().isNotFound());

        // Deleted ones disappear
        mockMvc.perform(rep.as(delete("/api/v1/activities/" + byRep))).andExpect(status().isNoContent());
        mockMvc.perform(admin.as(delete("/api/v1/activities/" + byAdmin))).andExpect(status().isNoContent());
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(rep.as(delete("/api/v1/activities/" + byRep))).andExpect(status().isNotFound());
        update(rep, byRep, "SMS", "Again", "2026-01-02T00:00:00Z", 2).andExpect(status().isNotFound());
    }

    @Test
    void deletingALeadDeletesItsActivitiesAlsoThoseOfColleaguesAndACustomerDeletionTakesTheOthers() throws Exception {
        UUID tenant = testData.createTenant("Activity Delete Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Ben Cooper");
        String leadId = lead(rep, "Shed", customerId);
        String onCustomer = createdId(log(rep, "customerId", customerId, "NOTE", "On customer", null));
        log(rep, "leadId", leadId, "NOTE", "Mine on lead", null).andExpect(status().isCreated());
        log(admin, "leadId", leadId, "NOTE", "Admin on lead", null).andExpect(status().isCreated());

        mockMvc.perform(rep.as(delete("/api/v1/leads/" + leadId))).andExpect(status().isNoContent());

        assertThat(count(
                        "select count(*) from activities where tenant_id = ? and deleted_at is not null and lead_id is not null",
                        tenant))
                .isEqualTo(2);
        assertThat(count("select count(*) from activities where tenant_id = ? and deleted_at is null", tenant))
                .isEqualTo(1);
        mockMvc.perform(rep.as(get("/api/v1/activities?leadId=" + leadId))).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(jsonPath("$.items[0].id").value(onCustomer));

        mockMvc.perform(admin.as(delete("/api/v1/customers/" + customerId))).andExpect(status().isNoContent());
        assertThat(count("select count(*) from activities where tenant_id = ? and deleted_at is null", tenant))
                .isZero();
    }

    @Test
    void winningALeadLinksItsActivitiesToTheNewProjectAndTheyStayOnTheLead() throws Exception {
        UUID tenant = testData.createTenant("Activity Win Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Hana Reid");
        String leadId = lead(rep, "Deck", customerId);
        log(rep, "leadId", leadId, "CALL", "Before the win", null).andExpect(status().isCreated());
        log(admin, "leadId", leadId, "NOTE", "Admin before the win", null).andExpect(status().isCreated());
        log(rep, "customerId", customerId, "NOTE", "Customer only", null).andExpect(status().isCreated());

        mockMvc.perform(rep.json(
                        post("/api/v1/leads/" + leadId + "/win"),
                        "{\"projectName\":\"Deck build\",\"amount\":100,\"version\":0}"))
                .andExpect(status().isOk());
        String projectId = jdbcClient
                .sql("select id from projects where tenant_id = ? and lead_id = ?")
                .params(tenant, UUID.fromString(leadId))
                .query(UUID.class)
                .single()
                .toString();

        mockMvc.perform(rep.as(get("/api/v1/activities?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(rep.as(get("/api/v1/activities?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1));
        // A new one on the project is not on the lead
        log(rep, "projectId", projectId, "NOTE", "After the win", null).andExpect(status().isCreated());
        mockMvc.perform(rep.as(get("/api/v1/activities?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(rep.as(get("/api/v1/activities?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void otherTenantsCannotReadOrChangeActivities() throws Exception {
        UUID tenant = testData.createTenant("Activity Tenant A Ltd");
        UUID other = testData.createTenant("Activity Tenant B Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);
        String activityId = createdId(log(rep, "customerId", customerId, "NOTE", "Secret", null));

        for (String[] record :
                List.of(new String[] {"customerId", customerId}, new String[] {"leadId", leadId}, new String[] {
                    "projectId", projectId
                })) {
            mockMvc.perform(stranger.as(get("/api/v1/activities?" + record[0] + "=" + record[1])))
                    .andExpect(status().isNotFound());
            log(stranger, record[0], record[1], "NOTE", "Intruder", null).andExpect(status().isNotFound());
        }
        update(stranger, activityId, "NOTE", "Hacked", "2026-01-01T00:00:00Z", 0)
                .andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(delete("/api/v1/activities/" + activityId))).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].content").value("Secret"));
    }

    private ResultActions log(
            Session session, String recordKey, String recordId, String type, String content, String at)
            throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/activities"),
                "{\"" + recordKey + "\":\"" + recordId + "\",\"type\":\"" + type + "\",\"content\":\"" + content + "\""
                        + (at == null ? "" : ",\"occurredAt\":\"" + at + "\"") + "}"));
    }

    private ResultActions update(Session session, String id, String type, String content, String at, int version)
            throws Exception {
        return mockMvc.perform(session.json(
                put("/api/v1/activities/" + id),
                "{\"type\":\"" + type + "\",\"content\":\"" + content + "\",\"occurredAt\":\"" + at + "\",\"version\":"
                        + version + "}"));
    }

    private String customer(Session session, String name) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/customers"),
                "{\"name\":\"" + name + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\"}")));
    }

    private String lead(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                        + idByName(session, "/api/v1/enquiry-types?pageSize=100", "$.items", "Installation")
                        + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\",\"customerId\":\"" + customerId + "\"}")));
    }

    private String project(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/projects"), "{\"customerId\":\"" + customerId + "\",\"name\":\"" + name + "\"}")));
    }

    private long count(String sql, UUID tenant) {
        return jdbcClient.sql(sql).param(tenant).query(Long.class).single();
    }

    private static String createdId(ResultActions result) throws Exception {
        String body =
                result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String idByName(Session session, String url, String root, String name) throws Exception {
        String body = mockMvc.perform(session.as(get(url)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(body, root + "[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }
}
