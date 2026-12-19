package nz.co.fernwork.crm.activities.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import nz.co.fernwork.crm.tenancy.member.MembershipStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class TaskApiTests {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Pacific/Auckland"));

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void tasksAreAddedAndListedOnACustomerALeadAndAProject() throws Exception {
        UUID tenant = testData.createTenant("Task Records Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);

        String onCustomer = createdId(add(rep, "customerId", customerId, "Call back", null));
        String onLead = createdId(add(rep, "leadId", leadId, "Measure up", null));
        String onProject = createdId(add(rep, "projectId", projectId, "Order timber", null));

        // The customer's own list holds only the tasks on no lead or project
        mockMvc.perform(rep.as(get("/api/v1/tasks?customerId=" + customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onCustomer))
                .andExpect(jsonPath("$.items[0].title").value("Call back"))
                .andExpect(jsonPath("$.items[0].status").value("OPEN"))
                .andExpect(jsonPath("$.items[0].customerId").value(customerId))
                .andExpect(jsonPath("$.items[0].customerName").value("Aroha Smith"))
                .andExpect(jsonPath("$.items[0].lead").doesNotExist())
                .andExpect(jsonPath("$.items[0].project").doesNotExist())
                .andExpect(jsonPath("$.items[0].assignee.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.items[0].canEdit").value(true))
                .andExpect(jsonPath("$.items[0].group").value("NONE"))
                .andExpect(jsonPath("$.items[0].version").value(0));
        mockMvc.perform(rep.as(get("/api/v1/tasks?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onLead))
                .andExpect(jsonPath("$.items[0].lead.id").value(leadId))
                .andExpect(jsonPath("$.items[0].lead.name").value("Deck"));
        mockMvc.perform(rep.as(get("/api/v1/tasks?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onProject))
                .andExpect(jsonPath("$.items[0].project.name").value("Fence"));
        // My tasks holds all three
        mockMvc.perform(rep.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void theDueDateIsADayInTheTenantTimeZoneAndGivesTheGroup() throws Exception {
        UUID tenant = testData.createTenant("Task Due Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Kiri Tane");
        String yesterday = createdId(add(rep, "customerId", customerId, "Yesterday", TODAY.minusDays(1)));
        String today = createdId(add(rep, "customerId", customerId, "Today", TODAY));
        String inWeek = createdId(add(rep, "customerId", customerId, "Week", TODAY.plusDays(7)));
        String later = createdId(add(rep, "customerId", customerId, "Later", TODAY.plusDays(8)));
        String none = createdId(add(rep, "customerId", customerId, "None", null));

        assertThat(group(rep, yesterday)).isEqualTo("OVERDUE");
        assertThat(group(rep, today)).isEqualTo("TODAY");
        assertThat(group(rep, inWeek)).isEqualTo("WEEK");
        assertThat(group(rep, later)).isEqualTo("LATER");
        assertThat(group(rep, none)).isEqualTo("NONE");
        mockMvc.perform(rep.as(get("/api/v1/tasks?customerId=" + customerId)))
                .andExpect(
                        jsonPath("$.items[?(@.id == '" + today + "')].dueDate").value(contains(TODAY.toString())));
        // A due day ends at its last second in Pacific/Auckland
        assertThat(jdbcClient
                        .sql("select to_char(due_at at time zone 'Pacific/Auckland', 'YYYY-MM-DD HH24:MI:SS')"
                                + " from tasks where tenant_id = ? and id = ?")
                        .params(tenant, UUID.fromString(today))
                        .query(String.class)
                        .single())
                .isEqualTo(TODAY + " 23:59:59");
        // A done task has no group
        changeStatus(rep, today, "DONE", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.completedAt").exists())
                .andExpect(jsonPath("$.group").doesNotExist());
    }

    @Test
    void openTasksComeFirstByDueDateThenDoneOnes() throws Exception {
        UUID tenant = testData.createTenant("Task Order Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Hemi Ngata");
        String undated = createdId(add(rep, "customerId", customerId, "undated", null));
        String late = createdId(add(rep, "customerId", customerId, "late", TODAY.plusDays(20)));
        String soon = createdId(add(rep, "customerId", customerId, "soon", TODAY.plusDays(2)));
        String done = createdId(add(rep, "customerId", customerId, "done", TODAY.minusDays(5)));
        changeStatus(rep, done, "DONE", 0).andExpect(status().isOk());

        mockMvc.perform(rep.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.items[0].id").value(soon))
                .andExpect(jsonPath("$.items[1].id").value(late))
                .andExpect(jsonPath("$.items[2].id").value(undated))
                .andExpect(jsonPath("$.items[3].id").value(done));
        mockMvc.perform(rep.as(get("/api/v1/tasks?status=DONE")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(done));
        mockMvc.perform(rep.as(get("/api/v1/tasks?status=OPEN&page=2&pageSize=2")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(undated));
    }

    @Test
    void invalidInputIsRefused() throws Exception {
        UUID tenant = testData.createTenant("Task Invalid Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Mere Walker");
        String leadId = lead(rep, "Deck", customerId);
        UUID inactive = testData.createUser(testData.uniqueEmail());
        testData.addMember(tenant, inactive, "Sales rep", MembershipStatus.INACTIVE);

        // None, or two, of the three ids
        send(rep, "{\"title\":\"x\"}").andExpect(status().isBadRequest()).andExpect(code("VALIDATION_FAILED"));
        send(rep, "{\"customerId\":\"" + customerId + "\",\"leadId\":\"" + leadId + "\",\"title\":\"x\"}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        // Blank and over-long title or description
        send(rep, "{\"customerId\":\"" + customerId + "\",\"title\":\"  \"}").andExpect(status().isBadRequest());
        send(rep, "{\"customerId\":\"" + customerId + "\",\"title\":\"" + "x".repeat(301) + "\"}")
                .andExpect(status().isBadRequest());
        send(
                        rep,
                        "{\"customerId\":\"" + customerId + "\",\"title\":\"x\",\"description\":\"" + "x".repeat(5001)
                                + "\"}")
                .andExpect(status().isBadRequest());
        send(rep, "{\"customerId\":\"" + customerId + "\",\"title\":\"" + "x".repeat(300) + "\"}")
                .andExpect(status().isCreated());
        // A reminder after the due time; equal is fine
        send(
                        rep,
                        "{\"customerId\":\"" + customerId + "\",\"title\":\"x\",\"dueDate\":\"2030-01-10\","
                                + "\"remindAt\":\"2030-01-11T00:00:00Z\"}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        send(
                        rep,
                        "{\"customerId\":\"" + customerId + "\",\"title\":\"x\",\"dueDate\":\"2030-01-10\","
                                + "\"remindAt\":\"2030-01-09T00:00:00Z\"}")
                .andExpect(status().isCreated());
        send(rep, "{\"customerId\":\"" + customerId + "\",\"title\":\"x\",\"dueDate\":\"not a date\"}")
                .andExpect(status().isBadRequest());
        // An assignee who is nobody, or not active
        for (UUID assignee : List.of(UUID.randomUUID(), inactive)) {
            send(admin, "{\"customerId\":\"" + customerId + "\",\"title\":\"x\",\"assigneeId\":\"" + assignee + "\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(code("VALIDATION_FAILED"));
        }
        // Paging limits
        mockMvc.perform(rep.as(get("/api/v1/tasks?page=0"))).andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/tasks?pageSize=101"))).andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/tasks?customerId=" + customerId + "&leadId=" + leadId)))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        assertThat(count("select count(*) from tasks where tenant_id = ?", tenant))
                .isEqualTo(2);

        // The same checks on an edit
        String id = createdId(add(rep, "customerId", customerId, "Edit me", null));
        update(rep, id, "  ", rep.userId(), "null", 0).andExpect(status().isBadRequest());
        mockMvc.perform(rep.json(
                        put("/api/v1/tasks/" + id),
                        "{\"title\":\"x\",\"dueDate\":\"2030-01-10\",\"remindAt\":\"2030-01-11T00:00:00Z\","
                                + "\"assigneeId\":\"" + rep.userId() + "\",\"version\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        mockMvc.perform(rep.json(put("/api/v1/tasks/" + id), "{\"title\":\"x\",\"version\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(put("/api/v1/tasks/" + id + "/status"), "{\"status\":\"PAUSED\",\"version\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anAssigneeNeedsToBeWithinTheReachOfTheRole() throws Exception {
        UUID tenant = testData.createTenant("Task Reach Ltd");
        UUID team = testData.createTeam(tenant, "Reach team");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        // A manager of the same team may open the rep's customer, so may hold tasks on it
        Session colleague = testSessions.signInNewMember(tenant, "Manager", team);
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Ben Cooper");

        // A rep may only give a task to themselves
        send(
                        rep,
                        "{\"customerId\":\"" + customerId + "\",\"title\":\"x\",\"assigneeId\":\"" + colleague.userId()
                                + "\"}")
                .andExpect(status().isForbidden())
                .andExpect(code("FORBIDDEN"));
        send(rep, "{\"customerId\":\"" + customerId + "\",\"title\":\"mine\",\"assigneeId\":\"" + rep.userId() + "\"}")
                .andExpect(status().isCreated());
        // An admin gives a task to the rep, and the rep sees it in My tasks
        String byAdmin = createdId(send(
                admin,
                "{\"customerId\":\"" + customerId + "\",\"title\":\"for rep\",\"assigneeId\":\"" + rep.userId()
                        + "\"}"));
        mockMvc.perform(rep.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[?(@.id == '" + byAdmin + "')].canEdit")
                        .value(contains(true)));
        mockMvc.perform(admin.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(0));

        // Reassigning is held to the same reach; the assignee and the creator can reassign
        String own = createdId(add(rep, "customerId", customerId, "own", null));
        update(rep, own, "own", colleague.userId(), null, 0).andExpect(status().isForbidden());
        update(admin, own, "own", colleague.userId(), null, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignee.id").value(colleague.userId().toString()))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(colleague.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(own));
        // The new assignee changes the task they hold
        update(colleague, own, "renamed", colleague.userId(), null, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("renamed"));
        // The creator (rep) lost the task but may still change it
        update(rep, own, "again", colleague.userId(), null, 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("again"));
    }

    @Test
    void aRepCannotUseTheRecordsOfAColleagueButStillSeesTasksAssignedToThem() throws Exception {
        UUID tenant = testData.createTenant("Task Scope Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);

        for (String[] record :
                List.of(new String[] {"customerId", customerId}, new String[] {"leadId", leadId}, new String[] {
                    "projectId", projectId
                })) {
            mockMvc.perform(colleague.as(get("/api/v1/tasks?" + record[0] + "=" + record[1])))
                    .andExpect(status().isNotFound())
                    .andExpect(code("NOT_FOUND"));
            add(colleague, record[0], record[1], "Sneaky", null).andExpect(status().isNotFound());
        }
        // An assignee must be able to open the record, so the colleague cannot be given a task on the rep's lead
        send(admin, "{\"leadId\":\"" + leadId + "\",\"title\":\"No\",\"assigneeId\":\"" + colleague.userId() + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        // The colleague holds the records while the admin assigns, then the rep takes them back
        setOwner(leadId, "leads", colleague.userId());
        setOwner(projectId, "projects", colleague.userId());
        String onLead = createdId(send(
                admin,
                "{\"leadId\":\"" + leadId + "\",\"title\":\"On lead\",\"assigneeId\":\"" + colleague.userId() + "\"}"));
        String onProject = createdId(send(
                admin,
                "{\"projectId\":\"" + projectId + "\",\"title\":\"On project\",\"assigneeId\":\"" + colleague.userId()
                        + "\"}"));
        setOwner(leadId, "leads", rep.userId());
        setOwner(projectId, "projects", rep.userId());

        // Both are in My tasks of the colleague, without the names of the records they cannot open
        mockMvc.perform(colleague.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(
                        jsonPath("$.items[?(@.id == '" + onLead + "')].lead.id").value(contains(leadId)))
                .andExpect(jsonPath("$.items[?(@.id == '" + onLead + "')].lead.name")
                        .isEmpty())
                .andExpect(jsonPath("$.items[?(@.id == '" + onProject + "')].project.id")
                        .value(contains(projectId)))
                .andExpect(jsonPath("$.items[?(@.id == '" + onProject + "')].project.name")
                        .isEmpty());
        // The colleague still may not open those records' lists
        mockMvc.perform(colleague.as(get("/api/v1/tasks?leadId=" + leadId))).andExpect(status().isNotFound());
        // The rep sees the names, and the admin's tasks in the lists of the records
        mockMvc.perform(rep.as(get("/api/v1/tasks?leadId=" + leadId)))
                .andExpect(jsonPath("$.items[0].lead.name").value("Deck"))
                .andExpect(jsonPath("$.items[0].assignee.id")
                        .value(colleague.userId().toString()))
                .andExpect(jsonPath("$.items[0].canEdit").value(false));
        // The colleague works on what they hold: mark done and open again, edit, but nobody else's
        changeStatus(colleague, onLead, "DONE", 0).andExpect(status().isOk());
        changeStatus(colleague, onLead, "OPEN", 1).andExpect(status().isOk());
        update(colleague, onProject, "Renamed", colleague.userId(), null, 0).andExpect(status().isOk());
        assertThat(count("select count(*) from tasks where tenant_id = ? and deleted_at is null", tenant))
                .isEqualTo(2);
    }

    @Test
    void theAssigneeMustMayOpenTheRecordUnderTheirOwnScopeOnCreateAndReassign() throws Exception {
        UUID tenant = testData.createTenant("Task Assignee Scope Ltd");
        UUID team = testData.createTeam(tenant, "Team A");
        UUID otherTeam = testData.createTeam(tenant, "Team B");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session sameTeamManager = testSessions.signInNewMember(tenant, "Manager", team);
        Session otherTeamManager = testSessions.signInNewMember(tenant, "Manager", otherTeam);
        Session otherRep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);

        // OWN scope: only their own records
        assignOnLead(admin, leadId, otherRep.userId())
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        // TEAM scope: the team's records, not those of another team
        assignOnLead(admin, leadId, otherTeamManager.userId())
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        assignOnLead(admin, leadId, sameTeamManager.userId()).andExpect(status().isCreated());
        // ALL scope, and the owner
        assignOnLead(admin, leadId, admin.userId()).andExpect(status().isCreated());
        assignOnLead(admin, leadId, rep.userId()).andExpect(status().isCreated());
        assertThat(count("select count(*) from tasks where tenant_id = ?", tenant))
                .isEqualTo(3);

        // The same rule on a reassign
        String id = createdId(add(rep, "leadId", leadId, "Mine", null));
        update(admin, id, "Mine", otherRep.userId(), null, 0)
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        update(admin, id, "Mine", otherTeamManager.userId(), null, 0)
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        update(admin, id, "Mine", sameTeamManager.userId(), null, 0)
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.assignee.id").value(sameTeamManager.userId().toString()));
        // A record without an owner is open to everybody
        jdbcClient
                .sql("update customers set owner_id = null, team_id = null, stage_id = null where id = ?")
                .param(UUID.fromString(customerId))
                .update();
        String onCustomer = createdId(add(admin, "customerId", customerId, "Anyone", null));
        update(admin, onCustomer, "Anyone", otherRep.userId(), null, 0).andExpect(status().isOk());
    }

    @Test
    void anyoneWhoMayOpenTheRecordMarksTasksDoneButOnlyTheAssigneeCreatorOrAdminEdits() throws Exception {
        UUID tenant = testData.createTenant("Task Status Ltd");
        UUID team = testData.createTeam(tenant, "Status team");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session colleague = testSessions.signInNewMember(tenant, "Manager", team);
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Hana Reid");
        // The admin's task for the colleague on the rep's customer: the rep may open it, but is neither
        // assignee nor creator
        String id = createdId(send(
                admin,
                "{\"customerId\":\"" + customerId + "\",\"title\":\"Theirs\",\"assigneeId\":\"" + colleague.userId()
                        + "\"}"));

        update(rep, id, "Mine now", rep.userId(), null, 0).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(delete("/api/v1/tasks/" + id))).andExpect(status().isNotFound());
        changeStatus(rep, id, "DONE", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.canEdit").value(false));
        // Already in that state, a stale version, and an unknown task
        changeStatus(rep, id, "DONE", 1).andExpect(status().isConflict()).andExpect(code("CONFLICT"));
        changeStatus(rep, id, "OPEN", 0).andExpect(status().isConflict()).andExpect(code("CONCURRENCY_CONFLICT"));
        changeStatus(rep, id, "OPEN", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.completedAt").doesNotExist());
        changeStatus(rep, id, "OPEN", 2).andExpect(status().isConflict()).andExpect(code("CONFLICT"));
        changeStatus(rep, UUID.randomUUID().toString(), "DONE", 0).andExpect(status().isNotFound());

        // A stale edit
        update(admin, id, "Edited", colleague.userId(), null, 0)
                .andExpect(status().isConflict())
                .andExpect(code("CONCURRENCY_CONFLICT"));
        update(admin, id, "Edited", colleague.userId(), "\"2031-02-03\"", 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueDate").value("2031-02-03"))
                .andExpect(jsonPath("$.title").value("Edited"));
    }

    @Test
    void aTaskOfAnotherPersonOnARecordTheMemberCannotOpenCannotBeMarkedDone() throws Exception {
        UUID tenant = testData.createTenant("Task Hidden Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Mere Walker");
        String id = createdId(add(rep, "customerId", customerId, "Private", null));

        changeStatus(colleague, id, "DONE", 0).andExpect(status().isNotFound());
        update(colleague, id, "Mine", colleague.userId(), null, 0).andExpect(status().isNotFound());
        mockMvc.perform(colleague.as(delete("/api/v1/tasks/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(colleague.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(0));
        assertThat(count("select count(*) from tasks where tenant_id = ? and status = 'OPEN'", tenant))
                .isEqualTo(1);
    }

    @Test
    void deletedTasksDisappear() throws Exception {
        UUID tenant = testData.createTenant("Task Delete Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Ben Cooper");
        String mine = createdId(add(rep, "customerId", customerId, "Mine", null));
        String adminsForRep = createdId(send(
                admin,
                "{\"customerId\":\"" + customerId + "\",\"title\":\"Adm\",\"assigneeId\":\"" + rep.userId() + "\"}"));

        mockMvc.perform(rep.as(delete("/api/v1/tasks/" + mine))).andExpect(status().isNoContent());
        mockMvc.perform(admin.as(delete("/api/v1/tasks/" + adminsForRep))).andExpect(status().isNoContent());

        mockMvc.perform(rep.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(rep.as(get("/api/v1/tasks?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(rep.as(delete("/api/v1/tasks/" + mine))).andExpect(status().isNotFound());
        update(rep, mine, "Back", rep.userId(), null, 0).andExpect(status().isNotFound());
        changeStatus(rep, mine, "DONE", 0).andExpect(status().isNotFound());
        assertThat(count("select count(*) from tasks where tenant_id = ? and deleted_at is not null", tenant))
                .isEqualTo(2);
    }

    @Test
    void deletingALeadDeletesItsTasksAlsoThoseOfColleaguesAndACustomerDeletionTakesTheOthers() throws Exception {
        UUID tenant = testData.createTenant("Task Cascade Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Ben Cooper");
        String leadId = lead(rep, "Shed", customerId);
        String onCustomer = createdId(add(rep, "customerId", customerId, "On customer", null));
        add(rep, "leadId", leadId, "Mine on lead", null).andExpect(status().isCreated());
        add(admin, "leadId", leadId, "Admin on lead", null).andExpect(status().isCreated());

        mockMvc.perform(rep.as(delete("/api/v1/leads/" + leadId))).andExpect(status().isNoContent());

        assertThat(count(
                        "select count(*) from tasks where tenant_id = ? and deleted_at is not null and lead_id is not null",
                        tenant))
                .isEqualTo(2);
        mockMvc.perform(rep.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onCustomer));
        mockMvc.perform(admin.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(0));

        mockMvc.perform(admin.as(delete("/api/v1/customers/" + customerId))).andExpect(status().isNoContent());
        assertThat(count("select count(*) from tasks where tenant_id = ? and deleted_at is null", tenant))
                .isZero();
        mockMvc.perform(rep.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void winningALeadLinksItsTasksToTheNewProjectAndTheyStayOnTheLead() throws Exception {
        UUID tenant = testData.createTenant("Task Win Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Hana Reid");
        String leadId = lead(rep, "Deck", customerId);
        add(rep, "leadId", leadId, "Before the win", null).andExpect(status().isCreated());
        add(admin, "leadId", leadId, "Admin before the win", null).andExpect(status().isCreated());
        add(rep, "customerId", customerId, "Customer only", null).andExpect(status().isCreated());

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

        mockMvc.perform(rep.as(get("/api/v1/tasks?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].project.name").value("Deck build"));
        mockMvc.perform(rep.as(get("/api/v1/tasks?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(rep.as(get("/api/v1/tasks?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1));
        add(rep, "projectId", projectId, "After the win", null).andExpect(status().isCreated());
        mockMvc.perform(rep.as(get("/api/v1/tasks?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(rep.as(get("/api/v1/tasks?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void otherTenantsCannotReadOrChangeTasks() throws Exception {
        UUID tenant = testData.createTenant("Task Tenant A Ltd");
        UUID other = testData.createTenant("Task Tenant B Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String customerId = customer(admin, "Aroha Smith");
        String leadId = lead(admin, "Deck", customerId);
        String projectId = project(admin, "Fence", customerId);
        String taskId = createdId(add(admin, "customerId", customerId, "Secret", null));

        for (String[] record :
                List.of(new String[] {"customerId", customerId}, new String[] {"leadId", leadId}, new String[] {
                    "projectId", projectId
                })) {
            mockMvc.perform(stranger.as(get("/api/v1/tasks?" + record[0] + "=" + record[1])))
                    .andExpect(status().isNotFound());
            add(stranger, record[0], record[1], "Intruder", null).andExpect(status().isNotFound());
        }
        // Assigning to a user of another tenant is not possible either
        send(
                        admin,
                        "{\"customerId\":\"" + customerId + "\",\"title\":\"x\",\"assigneeId\":\"" + stranger.userId()
                                + "\"}")
                .andExpect(status().isBadRequest());
        update(stranger, taskId, "Hacked", stranger.userId(), null, 0).andExpect(status().isNotFound());
        changeStatus(stranger, taskId, "DONE", 0).andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(delete("/api/v1/tasks/" + taskId))).andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(get("/api/v1/tasks")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(admin.as(get("/api/v1/tasks?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Secret"));
    }

    private static org.springframework.test.web.servlet.ResultMatcher code(String code) {
        return jsonPath("$.code").value(code);
    }

    private String group(Session session, String id) throws Exception {
        String body = mockMvc.perform(session.as(get("/api/v1/tasks?customerId=" + customerOf(id))))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> groups = JsonPath.read(body, "$.items[?(@.id == '" + id + "')].group");
        return groups.getFirst();
    }

    private String customerOf(String taskId) {
        return jdbcClient
                .sql("select customer_id from tasks where id = ?")
                .param(UUID.fromString(taskId))
                .query(UUID.class)
                .single()
                .toString();
    }

    private ResultActions add(Session session, String recordKey, String recordId, String title, LocalDate dueDate)
            throws Exception {
        return send(
                session,
                "{\"" + recordKey + "\":\"" + recordId + "\",\"title\":\"" + title + "\""
                        + (dueDate == null ? "" : ",\"dueDate\":\"" + dueDate + "\"") + "}");
    }

    private ResultActions assignOnLead(Session session, String leadId, UUID assignee) throws Exception {
        return send(session, "{\"leadId\":\"" + leadId + "\",\"title\":\"x\",\"assigneeId\":\"" + assignee + "\"}");
    }

    private ResultActions send(Session session, String body) throws Exception {
        return mockMvc.perform(session.json(post("/api/v1/tasks"), body));
    }

    /** dueDate is the JSON text of the date (quoted), or null / "null" for none. */
    private ResultActions update(Session session, String id, String title, UUID assigneeId, String dueDate, int version)
            throws Exception {
        boolean dated = dueDate != null && !dueDate.equals("null");
        return mockMvc.perform(session.json(
                put("/api/v1/tasks/" + id),
                "{\"title\":\"" + title + "\"" + (dated ? ",\"dueDate\":" + dueDate : "") + ",\"assigneeId\":\""
                        + assigneeId + "\",\"version\":" + version + "}"));
    }

    private ResultActions changeStatus(Session session, String id, String taskStatus, int version) throws Exception {
        return mockMvc.perform(session.json(
                put("/api/v1/tasks/" + id + "/status"),
                "{\"status\":\"" + taskStatus + "\",\"version\":" + version + "}"));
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

    private void setOwner(String id, String table, UUID owner) {
        jdbcClient
                .sql("update " + table + " set owner_id = ? where id = ?")
                .params(owner, UUID.fromString(id))
                .update();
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
