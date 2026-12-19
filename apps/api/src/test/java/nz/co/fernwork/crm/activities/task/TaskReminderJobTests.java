package nz.co.fernwork.crm.activities.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

@IntegrationTest
class TaskReminderJobTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Autowired
    TaskReminderJob taskReminderJob;

    @Test
    void aDueReminderTellsTheAssigneeOnceAndOnlyInItsOwnTenant() throws Exception {
        UUID tenant = testData.createTenant("Reminder Ltd");
        UUID other = testData.createTenant("Reminder Other Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String dueForColleague = task(rep, customerId, "Ring about the deck", colleague.userId(), true);
        String dueForRep = task(rep, customerId, "Send the plan", rep.userId(), true);
        String later = task(rep, customerId, "Check in next month", rep.userId(), true);
        String noReminder = task(rep, customerId, "No reminder", rep.userId(), false);
        String strangerCustomer = customer(stranger, "Other Customer");
        String strangersTask = task(stranger, strangerCustomer, "Other tenant", stranger.userId(), true);
        for (String id : List.of(dueForColleague, dueForRep, strangersTask)) {
            jdbcClient
                    .sql("update tasks set remind_at = now() - interval '1 minute' where id = ?")
                    .param(UUID.fromString(id))
                    .update();
        }

        assertThat(taskReminderJob.tenantsWithDueReminders()).containsExactlyInAnyOrder(tenant, other);
        taskReminderJob.sendDueReminders(tenant);

        assertThat(told(tenant, colleague.userId(), dueForColleague)).isEqualTo(1);
        assertThat(told(tenant, rep.userId(), dueForRep)).isEqualTo(1);
        assertThat(told(tenant, rep.userId(), later)).isZero();
        assertThat(told(tenant, rep.userId(), noReminder)).isZero();
        // The other tenant is not touched by a job of this tenant
        assertThat(told(other, stranger.userId(), strangersTask)).isZero();
        assertThat(taskReminderJob.tenantsWithDueReminders()).containsExactly(other);
        // Sending again tells nobody twice
        taskReminderJob.sendDueReminders(tenant);
        assertThat(told(tenant, colleague.userId(), dueForColleague)).isEqualTo(1);

        taskReminderJob.sendDueReminders(other);
        assertThat(told(other, stranger.userId(), strangersTask)).isEqualTo(1);
        assertThat(taskReminderJob.tenantsWithDueReminders()).isEmpty();
    }

    @Test
    void aChangedReminderTimeIsSentAgainAndDoneOrDeletedTasksAreNot() throws Exception {
        UUID tenant = testData.createTenant("Reminder Again Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Mere Walker");
        String again = task(rep, customerId, "Again", rep.userId(), true);
        String done = task(rep, customerId, "Done", rep.userId(), true);
        String deleted = task(rep, customerId, "Deleted", rep.userId(), true);
        jdbcClient
                .sql("update tasks set remind_at = now() - interval '1 minute' where tenant_id = ?")
                .param(tenant)
                .update();
        mockMvc.perform(rep.json(
                        put("/api/v1/tasks/" + done + "/status"),
                        "{\"status\":\"DONE\",\"version\":" + version(rep, done) + "}"))
                .andExpect(status().isOk());
        mockMvc.perform(rep.as(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                        "/api/v1/tasks/" + deleted)))
                .andExpect(status().isNoContent());

        taskReminderJob.sendDueReminders(tenant);

        assertThat(told(tenant, rep.userId(), again)).isEqualTo(1);
        assertThat(told(tenant, rep.userId(), done)).isZero();
        assertThat(told(tenant, rep.userId(), deleted)).isZero();
        // Moving the reminder later and letting it pass again sends one more
        mockMvc.perform(rep.json(
                        put("/api/v1/tasks/" + again),
                        "{\"title\":\"Again\",\"assigneeId\":\"" + rep.userId()
                                + "\",\"remindAt\":\"2031-01-01T00:00:00Z\",\"version\":" + version(rep, again) + "}"))
                .andExpect(status().isOk());
        jdbcClient
                .sql("update tasks set remind_at = now() - interval '1 second' where id = ?")
                .param(UUID.fromString(again))
                .update();
        taskReminderJob.sendDueReminders(tenant);
        assertThat(told(tenant, rep.userId(), again)).isEqualTo(2);
    }

    private int version(Session session, String taskId) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/tasks?pageSize=100")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Integer> versions = JsonPath.read(json, "$.items[?(@.id == '" + taskId + "')].version");
        return versions.getFirst();
    }

    private long told(UUID tenant, UUID user, String taskId) {
        return jdbcClient
                .sql("select count(*) from notifications where tenant_id = ? and user_id = ? and type = 'TASK_DUE'"
                        + " and entity_type = 'TASK' and entity_id = ?")
                .params(tenant, user, UUID.fromString(taskId))
                .query(Long.class)
                .single();
    }

    private String task(Session session, String customerId, String title, UUID assignee, boolean withReminder)
            throws Exception {
        String reminder = withReminder ? ",\"remindAt\":\"2030-01-09T00:00:00Z\"" : "";
        String json = mockMvc.perform(session.json(
                        post("/api/v1/tasks"),
                        "{\"customerId\":\"" + customerId + "\",\"title\":\"" + title + "\",\"assigneeId\":\""
                                + assignee + "\"" + reminder + "}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private String customer(Session session, String name) throws Exception {
        String sources = mockMvc.perform(session.as(get("/api/v1/lead-sources?pageSize=100")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(sources, "$.items[?(@.name == 'Email')].id");
        String json = mockMvc.perform(session.json(
                        post("/api/v1/customers"),
                        "{\"name\":\"" + name + "\",\"sourceId\":\"" + ids.getFirst() + "\",\"ownerId\":\""
                                + session.userId() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$.id");
    }
}
