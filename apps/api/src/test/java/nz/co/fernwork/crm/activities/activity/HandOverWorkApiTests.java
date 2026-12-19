package nz.co.fernwork.crm.activities.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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

/** What handing a lead or customer over does to tasks, meetings, the record's notes and notifications. */
@IntegrationTest
class HandOverWorkApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void handingALeadOverMovesTheOldOwnersOpenWorkOnItAndLeavesTheRest() throws Exception {
        UUID tenant = testData.createTenant("Hand Over Lead Work Ltd");
        UUID teamA = testData.createTeam(tenant, "Team A");
        UUID teamB = testData.createTeam(tenant, "Team B");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", teamA);
        Session newOwner = testSessions.signInNewMember(tenant, "Manager", teamB);
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);

        String openTask = task(rep, "leadId", leadId, "Open task");
        String doneTask = task(rep, "leadId", leadId, "Done task");
        mockMvc.perform(rep.json(put("/api/v1/tasks/" + doneTask + "/status"), "{\"status\":\"DONE\",\"version\":0}"))
                .andExpect(status().isOk());
        String adminsTask = task(admin, "leadId", leadId, "Admin task");
        String customerTask = task(rep, "customerId", customerId, "Customer task");
        String plannedMeeting = meeting(rep, "leadId", leadId, "Planned", 2);
        String doneMeeting = meeting(rep, "leadId", leadId, "Done", -2);
        mockMvc.perform(rep.json(
                        post("/api/v1/meetings/" + doneMeeting + "/result"), "{\"content\":\"Done\",\"version\":0}"))
                .andExpect(status().isOk());
        String adminsMeeting = meeting(admin, "leadId", leadId, "Admin meeting", 3);
        String customerMeeting = meeting(rep, "customerId", customerId, "Customer meeting", 4);

        handOverLead(rep, leadId, newOwner.userId(), "\"Please take over\"", 0).andExpect(status().isForbidden());
        handOverLead(admin, leadId, newOwner.userId(), "\"Please take over\"", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner.id").value(newOwner.userId().toString()));

        // The open work of the old owner on the lead moves, with the new team
        assertThat(ownerOf("tasks", openTask)).isEqualTo(newOwner.userId());
        assertThat(teamOf("tasks", openTask)).isEqualTo(teamB);
        assertThat(ownerOf("meetings", plannedMeeting)).isEqualTo(newOwner.userId());
        assertThat(teamOf("meetings", plannedMeeting)).isEqualTo(teamB);
        // Done work, other people's work and work on the customer stay
        assertThat(ownerOf("tasks", doneTask)).isEqualTo(rep.userId());
        assertThat(ownerOf("tasks", adminsTask)).isEqualTo(admin.userId());
        assertThat(ownerOf("tasks", customerTask)).isEqualTo(rep.userId());
        assertThat(ownerOf("meetings", doneMeeting)).isEqualTo(rep.userId());
        assertThat(ownerOf("meetings", adminsMeeting)).isEqualTo(admin.userId());
        assertThat(ownerOf("meetings", customerMeeting)).isEqualTo(rep.userId());
        // The note is on the lead, written by whoever handed it over, and the new owner is told
        assertThat(handOverNotes(tenant, "lead_id", leadId))
                .containsExactly("Handed over to Test User: Please take over");
        assertThat(handOverNotes(tenant, "customer_id", customerId)).hasSize(1);
        assertThat(jdbcClient
                        .sql("select owner_id from activities where tenant_id = ? and content like 'Handed over%'")
                        .param(tenant)
                        .query(UUID.class)
                        .single())
                .isEqualTo(admin.userId());
        assertThat(assigned(tenant, newOwner.userId(), "LEAD", leadId)).isEqualTo(1);
        assertThat(unread(newOwner)).isEqualTo(1);
        assertThat(unread(rep)).isZero();
        mockMvc.perform(newOwner.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(openTask));
    }

    @Test
    void theNoteIsOptionalBoundedAndHandingToYourselfTellsNobody() throws Exception {
        UUID tenant = testData.createTenant("Hand Over Note Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session other = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(other, "Hemi Ngata");
        String leadId = lead(other, "Deck", customerId);

        handOverLead(admin, leadId, admin.userId(), "\"" + "x".repeat(2001) + "\"", 0)
                .andExpect(status().isBadRequest());
        handOverLead(admin, leadId, admin.userId(), null, 0).andExpect(status().isOk());
        assertThat(handOverNotes(tenant, "lead_id", leadId)).containsExactly("Handed over to Test User");
        // To oneself: no notification
        assertThat(count("select count(*) from notifications where tenant_id = ?", tenant))
                .isZero();
        // A blank note counts as none; the longest note is accepted
        handOverLead(admin, leadId, other.userId(), "\"   \"", 1).andExpect(status().isOk());
        handOverLead(admin, leadId, admin.userId(), "\"" + "y".repeat(2000) + "\"", 2)
                .andExpect(status().isOk());
        assertThat(handOverNotes(tenant, "lead_id", leadId)).hasSize(3);
        assertThat(handOverNotes(tenant, "lead_id", leadId)).contains("Handed over to Test User");
        assertThat(assigned(tenant, other.userId(), "LEAD", leadId)).isEqualTo(1);
        assertThat(count("select count(*) from notifications where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    @Test
    void handingACustomerOverMovesItsOwnWorkAndWithMoveOpenLeadsTheLeadsWorkToo() throws Exception {
        UUID tenant = testData.createTenant("Hand Over Customer Work Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session newOwner = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Mere Walker");
        String movingLead = lead(rep, "Moves along", customerId);
        String colleaguesLead = lead(admin, "Colleague lead", customerId, colleague.userId());
        String customerTask = task(rep, "customerId", customerId, "Customer task");
        String leadTask = task(rep, "leadId", movingLead, "Lead task");
        String colleaguesTask = task(admin, "leadId", colleaguesLead, "Other lead task");
        String customerMeeting = meeting(rep, "customerId", customerId, "Customer meeting", 2);
        String leadMeeting = meeting(rep, "leadId", movingLead, "Lead meeting", 3);

        handOverCustomer(admin, customerId, newOwner.userId(), "\"Over to you\"", true, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner.id").value(newOwner.userId().toString()));

        assertThat(ownerOf("tasks", customerTask)).isEqualTo(newOwner.userId());
        assertThat(ownerOf("tasks", leadTask)).isEqualTo(newOwner.userId());
        assertThat(ownerOf("meetings", customerMeeting)).isEqualTo(newOwner.userId());
        assertThat(ownerOf("meetings", leadMeeting)).isEqualTo(newOwner.userId());
        assertThat(ownerOf("leads", movingLead)).isEqualTo(newOwner.userId());
        // The lead of a colleague stays, with the admin's task on it
        assertThat(ownerOf("leads", colleaguesLead)).isEqualTo(colleague.userId());
        assertThat(ownerOf("tasks", colleaguesTask)).isEqualTo(admin.userId());
        // Only the customer gets the note and the new owner one notification
        assertThat(handOverNotes(tenant, "customer_id", customerId))
                .containsExactly("Handed over to Test User: Over to you");
        assertThat(count("select count(*) from activities where tenant_id = ? and lead_id is not null", tenant))
                .isZero();
        assertThat(assigned(tenant, newOwner.userId(), "CUSTOMER", customerId)).isEqualTo(1);
        assertThat(count("select count(*) from notifications where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    @Test
    void withoutMoveOpenLeadsTheWorkOnItsLeadsStays() throws Exception {
        UUID tenant = testData.createTenant("Hand Over Customer Only Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session newOwner = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Tama Ruru");
        String leadId = lead(rep, "Stays", customerId);
        String customerTask = task(rep, "customerId", customerId, "Customer task");
        String leadTask = task(rep, "leadId", leadId, "Lead task");
        String leadMeeting = meeting(rep, "leadId", leadId, "Lead meeting", 3);

        handOverCustomer(admin, customerId, newOwner.userId(), null, false, 0).andExpect(status().isOk());

        assertThat(ownerOf("tasks", customerTask)).isEqualTo(newOwner.userId());
        assertThat(ownerOf("tasks", leadTask)).isEqualTo(rep.userId());
        assertThat(ownerOf("meetings", leadMeeting)).isEqualTo(rep.userId());
        assertThat(ownerOf("leads", leadId)).isEqualTo(rep.userId());
        assertThat(handOverNotes(tenant, "customer_id", customerId)).containsExactly("Handed over to Test User");
    }

    @Test
    void anEnquiryOnlyCustomerGetsTheNoteAndTheNotificationAndNothingMoves() throws Exception {
        UUID tenant = testData.createTenant("Hand Over Enquiry Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = createdId(mockMvc.perform(admin.json(
                post("/api/v1/customers"),
                "{\"name\":\"Enquirer\",\"sourceId\":\"" + idByName(admin, "/api/v1/lead-sources?pageSize=100", "Email")
                        + "\"}")));
        String adminsTask = task(admin, "customerId", customerId, "Admin task");
        String adminsMeeting = meeting(admin, "customerId", customerId, "Admin meeting", 2);

        handOverCustomer(admin, customerId, rep.userId(), "\"First owner\"", true, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enquiryOnly").value(false))
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()));

        assertThat(ownerOf("tasks", adminsTask)).isEqualTo(admin.userId());
        assertThat(ownerOf("meetings", adminsMeeting)).isEqualTo(admin.userId());
        assertThat(handOverNotes(tenant, "customer_id", customerId))
                .containsExactly("Handed over to Test User: First owner");
        assertThat(assigned(tenant, rep.userId(), "CUSTOMER", customerId)).isEqualTo(1);
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].type").value("NOTE"));
    }

    @Test
    void otherTenantsCannotHandOverAndNobodyIsToldOrMoved() throws Exception {
        UUID tenant = testData.createTenant("Hand Over Tenant A Ltd");
        UUID other = testData.createTenant("Hand Over Tenant B Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String customerId = customer(admin, "Ben Cooper");
        String leadId = lead(admin, "Deck", customerId);
        String taskId = task(admin, "leadId", leadId, "Mine");

        handOverLead(stranger, leadId, stranger.userId(), null, 0).andExpect(status().isNotFound());
        handOverCustomer(stranger, customerId, stranger.userId(), null, true, 0).andExpect(status().isNotFound());
        // A member of another tenant cannot receive the lead either
        handOverLead(admin, leadId, stranger.userId(), null, 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        assertThat(ownerOf("tasks", taskId)).isEqualTo(admin.userId());
        assertThat(count("select count(*) from notifications where tenant_id in (?)", tenant))
                .isZero();
        assertThat(count("select count(*) from notifications where tenant_id in (?)", other))
                .isZero();
        assertThat(count("select count(*) from activities where tenant_id = ?", tenant))
                .isZero();
        assertThat(unread(colleague)).isZero();
    }

    private List<String> handOverNotes(UUID tenant, String column, String id) {
        return jdbcClient
                .sql("select content from activities where tenant_id = ? and " + column
                        + " = ? and type = 'NOTE' and content like 'Handed over to%' order by created_at")
                .params(tenant, UUID.fromString(id))
                .query(String.class)
                .list();
    }

    private long assigned(UUID tenant, UUID user, String entityType, String entityId) {
        return jdbcClient
                .sql("select count(*) from notifications where tenant_id = ? and user_id = ?"
                        + " and type = 'RECORD_ASSIGNED' and entity_type = ? and entity_id = ?")
                .params(tenant, user, entityType, UUID.fromString(entityId))
                .query(Long.class)
                .single();
    }

    private long unread(Session session) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/notifications/unread-count")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(json, "$.count")).longValue();
    }

    private UUID ownerOf(String table, String id) {
        return jdbcClient
                .sql("select owner_id from " + table + " where id = ?")
                .param(UUID.fromString(id))
                .query(UUID.class)
                .single();
    }

    private UUID teamOf(String table, String id) {
        return jdbcClient
                .sql("select team_id from " + table + " where id = ?")
                .param(UUID.fromString(id))
                .query(UUID.class)
                .single();
    }

    private long count(String sql, UUID tenant) {
        return jdbcClient.sql(sql).param(tenant).query(Long.class).single();
    }

    private ResultActions handOverLead(Session session, String id, UUID to, String noteJson, int version)
            throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/leads/" + id + "/hand-over"),
                "{\"toUserId\":\"" + to + "\"" + (noteJson == null ? "" : ",\"note\":" + noteJson) + ",\"version\":"
                        + version + "}"));
    }

    private ResultActions handOverCustomer(
            Session session, String id, UUID to, String noteJson, boolean moveOpenLeads, int version) throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/customers/" + id + "/hand-over"),
                "{\"toUserId\":\"" + to + "\"" + (noteJson == null ? "" : ",\"note\":" + noteJson)
                        + ",\"moveOpenLeads\":" + moveOpenLeads + ",\"version\":" + version + "}"));
    }

    private String task(Session session, String recordKey, String recordId, String title) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/tasks"), "{\"" + recordKey + "\":\"" + recordId + "\",\"title\":\"" + title + "\"}")));
    }

    private String meeting(Session session, String recordKey, String recordId, String title, int hours)
            throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/meetings"),
                "{\"" + recordKey + "\":\"" + recordId + "\",\"title\":\"" + title
                        + "\",\"type\":\"SITE\",\"startsAt\":\""
                        + Instant.now().plus(hours, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS)
                        + "\",\"durationMinutes\":30}")));
    }

    private String customer(Session session, String name) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/customers"),
                "{\"name\":\"" + name + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\"}")));
    }

    private String lead(Session session, String name, String customerId) throws Exception {
        return lead(session, name, customerId, session.userId());
    }

    private String lead(Session session, String name, String customerId, UUID ownerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                        + idByName(session, "/api/v1/enquiry-types?pageSize=100", "Installation")
                        + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "Email")
                        + "\",\"ownerId\":\"" + ownerId + "\",\"customerId\":\"" + customerId + "\"}")));
    }

    private static String createdId(ResultActions result) throws Exception {
        String json =
                result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private String idByName(Session session, String url, String name) throws Exception {
        String json = mockMvc.perform(session.as(get(url)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(json, "$.items[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }
}
