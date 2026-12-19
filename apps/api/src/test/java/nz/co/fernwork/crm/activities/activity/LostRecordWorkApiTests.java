package nz.co.fernwork.crm.activities.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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

/** A member who lost a record (by hand-over) can no longer change the work they wrote on it. */
@IntegrationTest
class LostRecordWorkApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void afterAHandOverTheOldOwnerCannotChangeTheirActivityMeetingOrMovedTask() throws Exception {
        UUID tenant = testData.createTenant("Lost Record Ltd");
        Session repA = testSessions.signInNewMember(tenant, "Sales rep");
        Session repB = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(repA, "Aroha Smith");
        String leadId = lead(repA, "Deck", customerId);
        String activityId = createdId(mockMvc.perform(repA.json(
                post("/api/v1/activities"), "{\"leadId\":\"" + leadId + "\",\"type\":\"NOTE\",\"content\":\"hi\"}")));
        String taskId = createdId(mockMvc.perform(repA.json(
                post("/api/v1/tasks"),
                "{\"leadId\":\"" + leadId + "\",\"title\":\"Open\",\"assigneeId\":\"" + repA.userId() + "\"}")));
        String meetingId = meeting(repA, leadId, -2);

        mockMvc.perform(admin.json(
                        post("/api/v1/leads/" + leadId + "/hand-over"),
                        "{\"toUserId\":\"" + repB.userId() + "\",\"version\":0}"))
                .andExpect(status().isOk());

        // The open task moved to B with the lead
        mockMvc.perform(repA.json(
                        put("/api/v1/tasks/" + taskId),
                        "{\"title\":\"x\",\"assigneeId\":\"" + repA.userId() + "\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(repA.as(delete("/api/v1/tasks/" + taskId))).andExpect(status().isNotFound());
        mockMvc.perform(repA.json(
                        put("/api/v1/activities/" + activityId),
                        "{\"type\":\"NOTE\",\"content\":\"x\",\"occurredAt\":\"" + Instant.now() + "\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(repA.as(delete("/api/v1/activities/" + activityId))).andExpect(status().isNotFound());
        mockMvc.perform(repA.json(
                        put("/api/v1/meetings/" + meetingId),
                        "{\"title\":\"x\",\"type\":\"SITE\",\"startsAt\":\"" + soon(5)
                                + "\",\"durationMinutes\":30,\"attendees\":[],\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(repA.json(
                        post("/api/v1/meetings/" + meetingId + "/result"), "{\"content\":\"x\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(repA.as(delete("/api/v1/meetings/" + meetingId))).andExpect(status().isNotFound());

        // Nothing changed, and the new owner still can
        assertThat(count("select count(*) from activities where id = ? and deleted_at is null", activityId))
                .isEqualTo(1);
        assertThat(count("select count(*) from meetings where id = ? and deleted_at is null", meetingId))
                .isEqualTo(1);
        mockMvc.perform(repB.json(
                        put("/api/v1/tasks/" + taskId),
                        "{\"title\":\"by B\",\"assigneeId\":\"" + repB.userId() + "\",\"version\":1}"))
                .andExpect(status().isOk());
    }

    @Test
    void aTaskStillAssignedToTheOldOwnerStaysTheirsButReassigningNeedsTheRecord() throws Exception {
        UUID tenant = testData.createTenant("Lost Task Ltd");
        Session repA = testSessions.signInNewMember(tenant, "Sales rep");
        Session repB = testSessions.signInNewMember(tenant, "Sales rep");
        Session repC = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(repA, "Mere Walker");
        String leadId = lead(repA, "Deck", customerId);
        // A done task is not moved by the hand-over, so it stays assigned to A
        String stays = createdId(mockMvc.perform(
                repA.json(post("/api/v1/tasks"), "{\"leadId\":\"" + leadId + "\",\"title\":\"Stays\"}")));
        mockMvc.perform(repA.json(put("/api/v1/tasks/" + stays + "/status"), "{\"status\":\"DONE\",\"version\":0}"))
                .andExpect(status().isOk());
        mockMvc.perform(admin.json(
                        post("/api/v1/leads/" + leadId + "/hand-over"),
                        "{\"toUserId\":\"" + repB.userId() + "\",\"version\":0}"))
                .andExpect(status().isOk());

        // A cannot open the lead any more but still holds the task
        mockMvc.perform(repA.as(get("/api/v1/leads/" + leadId))).andExpect(status().isNotFound());
        mockMvc.perform(repA.json(
                        put("/api/v1/tasks/" + stays),
                        "{\"title\":\"renamed\",\"assigneeId\":\"" + repA.userId() + "\",\"version\":1}"))
                .andExpect(status().isOk());
        // Reassigning is another matter: A cannot open the record
        mockMvc.perform(repA.json(
                        put("/api/v1/tasks/" + stays),
                        "{\"title\":\"renamed\",\"assigneeId\":\"" + repB.userId() + "\",\"version\":2}"))
                .andExpect(status().isNotFound());
        // A member who can open it reassigns, but only to someone who may open the record too
        mockMvc.perform(admin.json(
                        put("/api/v1/tasks/" + stays),
                        "{\"title\":\"renamed\",\"assigneeId\":\"" + repC.userId() + "\",\"version\":2}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(
                        put("/api/v1/tasks/" + stays),
                        "{\"title\":\"renamed\",\"assigneeId\":\"" + repB.userId() + "\",\"version\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignee.id").value(repB.userId().toString()));
    }

    @Test
    void theHolderOfAMeetingSavesTheResultAsExactlyOneActivity() throws Exception {
        UUID tenant = testData.createTenant("Meeting Result Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Hemi Ngata");
        String leadId = lead(rep, "Deck", customerId);
        String meetingId = meeting(rep, leadId, -2);

        mockMvc.perform(rep.json(
                        post("/api/v1/meetings/" + meetingId + "/result"), "{\"content\":\"Went well\",\"version\":0}"))
                .andExpect(status().isOk());

        assertThat(jdbcClient
                        .sql("select count(*) from activities where tenant_id = ?")
                        .param(tenant)
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void aNoteCannotMentionItsWriterAndOtherTypesCannotMentionAtAll() throws Exception {
        UUID tenant = testData.createTenant("Mention Self Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Kiri Tane");

        mockMvc.perform(admin.json(
                        post("/api/v1/activities"),
                        "{\"customerId\":\"" + customerId + "\",\"type\":\"NOTE\",\"content\":\"x\",\"mentionIds\":[\""
                                + admin.userId() + "\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(admin.json(
                        post("/api/v1/activities"),
                        "{\"customerId\":\"" + customerId + "\",\"type\":\"CALL\",\"content\":\"x\",\"mentionIds\":[\""
                                + colleague.userId() + "\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aCustomerThatTheMemberCannotOpenGivesNotFoundWhenLoggingAnActivity() throws Exception {
        UUID tenant = testData.createTenant("Customer Lock Ltd");
        Session repA = testSessions.signInNewMember(tenant, "Sales rep");
        Session repB = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(repA, "Ben Cooper");

        mockMvc.perform(repB.json(
                        post("/api/v1/activities"),
                        "{\"customerId\":\"" + customerId + "\",\"type\":\"NOTE\",\"content\":\"x\"}"))
                .andExpect(status().isNotFound());
        assertThat(jdbcClient
                        .sql("select count(*) from activities where tenant_id = ?")
                        .param(tenant)
                        .query(Long.class)
                        .single())
                .isZero();
    }

    private long count(String sql, String id) {
        return jdbcClient.sql(sql).param(UUID.fromString(id)).query(Long.class).single();
    }

    private static Instant soon(int hours) {
        return Instant.now().plus(hours, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
    }

    private String meeting(Session session, String leadId, int hours) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/meetings"),
                "{\"leadId\":\"" + leadId + "\",\"title\":\"Site\",\"type\":\"SITE\",\"startsAt\":\"" + soon(hours)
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
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                        + idByName(session, "/api/v1/enquiry-types?pageSize=100", "Installation")
                        + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\",\"customerId\":\"" + customerId + "\"}")));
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
