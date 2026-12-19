package nz.co.fernwork.crm.activities.meeting;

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
import org.springframework.test.web.servlet.ResultMatcher;

@IntegrationTest
class MeetingApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void meetingsArePlannedAndListedOnACustomerALeadAndAProject() throws Exception {
        UUID tenant = testData.createTenant("Meeting Records Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);

        String onCustomer = createdId(plan(rep, "customerId", customerId, "Phone catch-up", "PHONE", 30, soon(1)));
        String onLead = createdId(plan(rep, "leadId", leadId, "Measure up", "SITE", 60, soon(2)));
        String onProject = createdId(plan(rep, "projectId", projectId, "Kick-off", "TEAMS", 45, soon(3)));

        // The customer's own list holds only the meetings on no lead or project
        mockMvc.perform(rep.as(get("/api/v1/meetings?customerId=" + customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onCustomer))
                .andExpect(jsonPath("$.items[0].title").value("Phone catch-up"))
                .andExpect(jsonPath("$.items[0].type").value("PHONE"))
                .andExpect(jsonPath("$.items[0].durationMinutes").value(30))
                .andExpect(jsonPath("$.items[0].state").value("PLANNED"))
                .andExpect(jsonPath("$.items[0].customerName").value("Aroha Smith"))
                .andExpect(jsonPath("$.items[0].lead").doesNotExist())
                .andExpect(jsonPath("$.items[0].owner.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.items[0].canEdit").value(true))
                .andExpect(jsonPath("$.items[0].version").value(0));
        mockMvc.perform(rep.as(get("/api/v1/meetings?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onLead))
                .andExpect(jsonPath("$.items[0].lead.name").value("Deck"));
        mockMvc.perform(rep.as(get("/api/v1/meetings?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onProject))
                .andExpect(jsonPath("$.items[0].project.name").value("Fence"));
        // With no record: the meetings the member holds
        mockMvc.perform(rep.as(get("/api/v1/meetings")))
                .andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void plannedMeetingsComeFirstSoonestFirstThenDoneOnesLatestFirst() throws Exception {
        UUID tenant = testData.createTenant("Meeting Order Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Hemi Ngata");
        String late = createdId(plan(rep, "customerId", customerId, "late", "SITE", 30, soon(50)));
        String soonest = createdId(plan(rep, "customerId", customerId, "soon", "SITE", 30, soon(2)));
        String doneOld = createdId(plan(rep, "customerId", customerId, "done old", "SITE", 30, soon(-80)));
        String doneNew = createdId(plan(rep, "customerId", customerId, "done new", "SITE", 30, soon(-10)));
        saveResult(rep, doneOld, "Went well", 0).andExpect(status().isOk());
        saveResult(rep, doneNew, "Went well", 0).andExpect(status().isOk());

        mockMvc.perform(rep.as(get("/api/v1/meetings")))
                .andExpect(jsonPath("$.items[0].id").value(soonest))
                .andExpect(jsonPath("$.items[1].id").value(late))
                .andExpect(jsonPath("$.items[2].id").value(doneNew))
                .andExpect(jsonPath("$.items[3].id").value(doneOld));
        mockMvc.perform(rep.as(get("/api/v1/meetings?state=DONE")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].id").value(doneNew));
        // Only the meetings that start from the first time (included) and before the second (excluded)
        mockMvc.perform(rep.as(get("/api/v1/meetings?from=" + soon(-20) + "&to=" + soon(10))))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].id").value(soonest))
                .andExpect(jsonPath("$.items[1].id").value(doneNew));
        mockMvc.perform(rep.as(get("/api/v1/meetings?from=" + soon(10))))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(late));
        mockMvc.perform(rep.as(get("/api/v1/meetings?from=not-a-time"))).andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/meetings?state=PLANNED&page=2&pageSize=1")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(late));
    }

    @Test
    void invalidInputIsRefused() throws Exception {
        UUID tenant = testData.createTenant("Meeting Invalid Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Mere Walker");
        String leadId = lead(rep, "Deck", customerId);
        String start = soon(1);

        send(rep, "{\"title\":\"x\",\"type\":\"SITE\",\"startsAt\":\"" + start + "\",\"durationMinutes\":30}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        send(
                        rep,
                        "{\"customerId\":\"" + customerId + "\",\"leadId\":\"" + leadId + "\",\"title\":\"x\","
                                + "\"type\":\"SITE\",\"startsAt\":\"" + start + "\",\"durationMinutes\":30}")
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        // Blank and over-long title
        plan(rep, "customerId", customerId, "  ", "SITE", 30, start).andExpect(status().isBadRequest());
        plan(rep, "customerId", customerId, "x".repeat(301), "SITE", 30, start).andExpect(status().isBadRequest());
        plan(rep, "customerId", customerId, "x".repeat(300), "SITE", 30, start).andExpect(status().isCreated());
        // Duration edge values
        plan(rep, "customerId", customerId, "x", "SITE", 4, start).andExpect(status().isBadRequest());
        plan(rep, "customerId", customerId, "x", "SITE", 1441, start).andExpect(status().isBadRequest());
        plan(rep, "customerId", customerId, "x", "SITE", 0, start).andExpect(status().isBadRequest());
        plan(rep, "customerId", customerId, "x", "SITE", 5, start).andExpect(status().isCreated());
        plan(rep, "customerId", customerId, "x", "SITE", 1440, start).andExpect(status().isCreated());
        // Unknown type, missing start, bad dates
        plan(rep, "customerId", customerId, "x", "VIDEO", 30, start).andExpect(status().isBadRequest());
        send(rep, "{\"customerId\":\"" + customerId + "\",\"title\":\"x\",\"type\":\"SITE\",\"durationMinutes\":30}")
                .andExpect(status().isBadRequest());
        plan(rep, "customerId", customerId, "x", "SITE", 30, "not a date").andExpect(status().isBadRequest());
        // Place, note and attendees
        send(rep, body(customerId, "x", "SITE", 30, start) + ",\"place\":\"" + "p".repeat(501) + "\"}")
                .andExpect(status().isBadRequest());
        send(rep, body(customerId, "x", "SITE", 30, start) + ",\"note\":\"" + "n".repeat(5001) + "\"}")
                .andExpect(status().isBadRequest());
        send(rep, body(customerId, "x", "SITE", 30, start) + ",\"attendees\":[\"not-an-email\"]}")
                .andExpect(status().isBadRequest());
        send(rep, body(customerId, "x", "SITE", 30, start) + ",\"attendees\":[\"\"]}")
                .andExpect(status().isBadRequest());
        send(rep, body(customerId, "x", "SITE", 30, start) + ",\"attendees\":[\"a@example.com\",\"oops\"]}")
                .andExpect(status().isBadRequest());
        send(rep, body(customerId, "x", "SITE", 30, start) + ",\"attendees\":" + manyEmails(51) + "}")
                .andExpect(status().isBadRequest());
        send(rep, body(customerId, "x", "SITE", 30, start) + ",\"attendees\":" + manyEmails(50) + "}")
                .andExpect(status().isCreated());
        // Paging limits and two record ids
        mockMvc.perform(rep.as(get("/api/v1/meetings?page=0"))).andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/meetings?pageSize=101"))).andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/meetings?customerId=" + customerId + "&leadId=" + leadId)))
                .andExpect(status().isBadRequest())
                .andExpect(code("VALIDATION_FAILED"));
        mockMvc.perform(rep.as(get("/api/v1/meetings?state=LATER"))).andExpect(status().isBadRequest());
        assertThat(count("select count(*) from meetings where tenant_id = ?", tenant))
                .isEqualTo(4);

        // The same checks on an edit
        String id = createdId(plan(rep, "customerId", customerId, "Edit me", "SITE", 30, start));
        update(rep, id, "  ", "SITE", 30, 0, "[]").andExpect(status().isBadRequest());
        update(rep, id, "x", "SITE", 4, 0, "[]").andExpect(status().isBadRequest());
        update(rep, id, "x", "SITE", 1441, 0, "[]").andExpect(status().isBadRequest());
        update(rep, id, "x", "SITE", 30, 0, "[\"nope\"]").andExpect(status().isBadRequest());
        // The result: content is required and bounded
        saveResult(rep, id, "  ", 0).andExpect(status().isBadRequest());
        saveResult(rep, id, "x".repeat(10001), 0).andExpect(status().isBadRequest());
        mockMvc.perform(rep.json(post("/api/v1/meetings/" + id + "/result"), "{\"version\":0}"))
                .andExpect(status().isBadRequest());
        assertThat(count("select count(*) from activities where tenant_id = ?", tenant))
                .isZero();
    }

    @Test
    void attendeesAreEmailsDuplicatesAreRemovedAndTheyAreStoredAsAList() throws Exception {
        UUID tenant = testData.createTenant("Meeting Attendees Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Kiri Tane");

        String id = createdId(send(
                rep,
                body(customerId, "Invite", "TEAMS", 30, soon(1))
                        + ",\"attendees\":[\"a@example.com\",\"b@example.com\",\"a@example.com\"]}"));

        mockMvc.perform(rep.as(get("/api/v1/meetings?customerId=" + customerId)))
                .andExpect(jsonPath("$.items[0].attendees.length()").value(2))
                .andExpect(jsonPath("$.items[0].attendees[0]").value("a@example.com"))
                .andExpect(jsonPath("$.items[0].attendees[1]").value("b@example.com"));
        assertThat(jdbcClient
                        .sql("select jsonb_typeof(attendees) || ':' || jsonb_array_length(attendees)"
                                + " from meetings where tenant_id = ? and id = ?")
                        .params(tenant, UUID.fromString(id))
                        .query(String.class)
                        .single())
                .isEqualTo("array:2");
        // No attendees given: an empty list
        send(rep, body(customerId, "Solo", "SITE", 30, soon(2)) + "}").andExpect(status().isCreated());
        assertThat(count("select count(*) from meetings where tenant_id = ? and attendees = '[]'::jsonb", tenant))
                .isEqualTo(1);
    }

    @Test
    void aPlannedMeetingCanBeChangedButADoneOneCannot() throws Exception {
        UUID tenant = testData.createTenant("Meeting Edit Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Ben Cooper");
        String id = createdId(plan(rep, "customerId", customerId, "Before", "SITE", 30, soon(1)));

        update(rep, id, "After", "PHONE", 90, 0, "[\"c@example.com\"]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("After"))
                .andExpect(jsonPath("$.type").value("PHONE"))
                .andExpect(jsonPath("$.durationMinutes").value(90))
                .andExpect(jsonPath("$.attendees[0]").value("c@example.com"))
                .andExpect(jsonPath("$.version").value(1));
        // A stale version
        update(rep, id, "Stale", "PHONE", 90, 0, "[]")
                .andExpect(status().isConflict())
                .andExpect(code("CONCURRENCY_CONFLICT"));
        saveResult(rep, id, "Done", 1).andExpect(status().isOk());
        update(rep, id, "Late edit", "PHONE", 90, 2, "[]")
                .andExpect(status().isConflict())
                .andExpect(code("CONFLICT"));
        update(rep, UUID.randomUUID().toString(), "x", "PHONE", 90, 0, "[]").andExpect(status().isNotFound());
    }

    @Test
    void savingTheResultWritesAnActivityOfTheRightTypeAndMarksTheMeetingDone() throws Exception {
        UUID tenant = testData.createTenant("Meeting Result Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Hana Reid");
        String leadId = lead(rep, "Deck", customerId);
        String past = Instant.now()
                .minus(3, ChronoUnit.DAYS)
                .truncatedTo(ChronoUnit.MILLIS)
                .toString();
        String site = createdId(plan(rep, "leadId", leadId, "Visit", "SITE", 60, past));
        String phone = createdId(plan(rep, "leadId", leadId, "Call", "PHONE", 15, past));
        String teams = createdId(plan(rep, "leadId", leadId, "Online", "TEAMS", 30, past));

        saveResult(rep, site, "Measured the deck", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("DONE"))
                .andExpect(jsonPath("$.doneAt").exists())
                .andExpect(jsonPath("$.version").value(1));
        saveResult(rep, phone, "Agreed the price", 0).andExpect(status().isOk());
        saveResult(rep, teams, "Walked through the plan", 0).andExpect(status().isOk());

        assertThat(activityTypeOf(site)).isEqualTo("VISIT");
        assertThat(activityTypeOf(phone)).isEqualTo("CALL");
        assertThat(activityTypeOf(teams)).isEqualTo("NOTE");
        // Dated when the meeting started
        assertThat(jdbcClient
                        .sql("select occurred_at from activities where tenant_id = ? and meeting_id = ?")
                        .params(tenant, UUID.fromString(site))
                        .query(java.sql.Timestamp.class)
                        .single()
                        .toInstant())
                .isEqualTo(Instant.parse(past));
        // The result shows in the activity list of the lead
        mockMvc.perform(rep.as(get("/api/v1/activities?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[?(@.content == 'Measured the deck')].type")
                        .value(org.hamcrest.Matchers.contains("VISIT")));
        // A second result is a conflict and writes nothing
        saveResult(rep, site, "Again", 1).andExpect(status().isConflict()).andExpect(code("CONFLICT"));
        assertThat(count("select count(*) from activities where tenant_id = ?", tenant))
                .isEqualTo(3);
    }

    @Test
    void aMeetingStillAheadIsDatedNowWhenItsResultIsSaved() throws Exception {
        UUID tenant = testData.createTenant("Meeting Future Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Tama Ruru");
        String future = Instant.now()
                .plus(5, ChronoUnit.DAYS)
                .truncatedTo(ChronoUnit.MILLIS)
                .toString();
        String id = createdId(plan(rep, "customerId", customerId, "Ahead", "SITE", 60, future));
        Instant before = Instant.now();

        saveResult(rep, id, "Done early", 0).andExpect(status().isOk());

        Instant occurred = jdbcClient
                .sql("select occurred_at from activities where tenant_id = ? and meeting_id = ?")
                .params(tenant, UUID.fromString(id))
                .query(java.sql.Timestamp.class)
                .single()
                .toInstant();
        assertThat(occurred).isBetween(before.minusSeconds(1), Instant.now().plusSeconds(1));
        mockMvc.perform(rep.as(get("/api/v1/activities?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].type").value("VISIT"));
    }

    @Test
    void aRepCannotUseMeetingsOnARecordOfAColleague() throws Exception {
        UUID tenant = testData.createTenant("Meeting Scope Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);
        String id = createdId(plan(rep, "leadId", leadId, "Private", "SITE", 30, soon(1)));

        for (String[] record :
                List.of(new String[] {"customerId", customerId}, new String[] {"leadId", leadId}, new String[] {
                    "projectId", projectId
                })) {
            mockMvc.perform(colleague.as(get("/api/v1/meetings?" + record[0] + "=" + record[1])))
                    .andExpect(status().isNotFound())
                    .andExpect(code("NOT_FOUND"));
            plan(colleague, record[0], record[1], "Sneaky", "SITE", 30, soon(1)).andExpect(status().isNotFound());
        }
        // The colleague neither changes nor deletes the meeting, nor saves its result
        update(colleague, id, "Mine", "SITE", 30, 0, "[]").andExpect(status().isNotFound());
        saveResult(colleague, id, "Mine", 0).andExpect(status().isNotFound());
        mockMvc.perform(colleague.as(delete("/api/v1/meetings/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(colleague.as(get("/api/v1/meetings")))
                .andExpect(jsonPath("$.total").value(0));

        // An admin may open every record and change every meeting
        mockMvc.perform(admin.as(get("/api/v1/meetings?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].canEdit").value(true));
        update(admin, id, "By admin", "SITE", 30, 0, "[]").andExpect(status().isOk());
        assertThat(count("select count(*) from meetings where tenant_id = ? and deleted_at is null", tenant))
                .isEqualTo(1);
    }

    @Test
    void onlyTheHolderTheCreatorOrAnAdminChangesAMeetingButEveryoneWhoMayOpenTheRecordSeesIt() throws Exception {
        UUID tenant = testData.createTenant("Meeting Holder Ltd");
        UUID team = testData.createTeam(tenant, "Meeting team");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session manager = testSessions.signInNewMember(tenant, "Manager", team);
        String customerId = customer(rep, "Mere Walker");
        String id = createdId(plan(rep, "customerId", customerId, "Rep meeting", "SITE", 30, soon(1)));

        // The manager of the team opens the record and sees the meeting, but does not hold it
        mockMvc.perform(manager.as(get("/api/v1/meetings?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].canEdit").value(false));
        mockMvc.perform(manager.as(get("/api/v1/meetings")))
                .andExpect(jsonPath("$.total").value(0));
        update(manager, id, "Mine", "SITE", 30, 0, "[]").andExpect(status().isNotFound());
        saveResult(manager, id, "Mine", 0).andExpect(status().isNotFound());
        mockMvc.perform(manager.as(delete("/api/v1/meetings/" + id))).andExpect(status().isNotFound());

        // The manager's own meeting on the same record
        String managers = createdId(plan(manager, "customerId", customerId, "Manager meeting", "PHONE", 30, soon(2)));
        mockMvc.perform(rep.as(get("/api/v1/meetings?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[?(@.id == '" + managers + "')].canEdit")
                        .value(org.hamcrest.Matchers.contains(false)));
        mockMvc.perform(manager.as(get("/api/v1/meetings")))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void deletedMeetingsDisappear() throws Exception {
        UUID tenant = testData.createTenant("Meeting Delete Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Ben Cooper");
        String id = createdId(plan(rep, "customerId", customerId, "Gone", "SITE", 30, soon(1)));

        mockMvc.perform(rep.as(delete("/api/v1/meetings/" + id))).andExpect(status().isNoContent());

        mockMvc.perform(rep.as(get("/api/v1/meetings")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(rep.as(delete("/api/v1/meetings/" + id))).andExpect(status().isNotFound());
        update(rep, id, "Back", "SITE", 30, 0, "[]").andExpect(status().isNotFound());
        saveResult(rep, id, "Back", 0).andExpect(status().isNotFound());
        assertThat(count("select count(*) from meetings where tenant_id = ? and deleted_at is not null", tenant))
                .isEqualTo(1);
    }

    @Test
    void deletingALeadDeletesItsMeetingsAndACustomerDeletionTakesTheOthers() throws Exception {
        UUID tenant = testData.createTenant("Meeting Cascade Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Ben Cooper");
        String leadId = lead(rep, "Shed", customerId);
        String onCustomer = createdId(plan(rep, "customerId", customerId, "On customer", "SITE", 30, soon(1)));
        plan(rep, "leadId", leadId, "On lead", "SITE", 30, soon(2)).andExpect(status().isCreated());
        plan(admin, "leadId", leadId, "Admin on lead", "SITE", 30, soon(3)).andExpect(status().isCreated());

        mockMvc.perform(rep.as(delete("/api/v1/leads/" + leadId))).andExpect(status().isNoContent());

        assertThat(count(
                        "select count(*) from meetings where tenant_id = ? and deleted_at is not null and lead_id is not null",
                        tenant))
                .isEqualTo(2);
        mockMvc.perform(rep.as(get("/api/v1/meetings")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(onCustomer));

        mockMvc.perform(admin.as(delete("/api/v1/customers/" + customerId))).andExpect(status().isNoContent());
        assertThat(count("select count(*) from meetings where tenant_id = ? and deleted_at is null", tenant))
                .isZero();
    }

    @Test
    void winningALeadLinksItsMeetingsToTheNewProject() throws Exception {
        UUID tenant = testData.createTenant("Meeting Win Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Hana Reid");
        String leadId = lead(rep, "Deck", customerId);
        plan(rep, "leadId", leadId, "Before the win", "SITE", 30, soon(1)).andExpect(status().isCreated());
        plan(rep, "customerId", customerId, "Customer only", "SITE", 30, soon(2))
                .andExpect(status().isCreated());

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

        mockMvc.perform(rep.as(get("/api/v1/meetings?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].project.name").value("Deck build"));
        mockMvc.perform(rep.as(get("/api/v1/meetings?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1));
        mockMvc.perform(rep.as(get("/api/v1/meetings?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void otherTenantsCannotReadOrChangeMeetings() throws Exception {
        UUID tenant = testData.createTenant("Meeting Tenant A Ltd");
        UUID other = testData.createTenant("Meeting Tenant B Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String customerId = customer(admin, "Aroha Smith");
        String leadId = lead(admin, "Deck", customerId);
        String projectId = project(admin, "Fence", customerId);
        String id = createdId(plan(admin, "customerId", customerId, "Secret", "SITE", 30, soon(1)));

        for (String[] record :
                List.of(new String[] {"customerId", customerId}, new String[] {"leadId", leadId}, new String[] {
                    "projectId", projectId
                })) {
            mockMvc.perform(stranger.as(get("/api/v1/meetings?" + record[0] + "=" + record[1])))
                    .andExpect(status().isNotFound());
            plan(stranger, record[0], record[1], "Intruder", "SITE", 30, soon(1))
                    .andExpect(status().isNotFound());
        }
        update(stranger, id, "Hacked", "SITE", 30, 0, "[]").andExpect(status().isNotFound());
        saveResult(stranger, id, "Hacked", 0).andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(delete("/api/v1/meetings/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(get("/api/v1/meetings")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(admin.as(get("/api/v1/meetings?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Secret"));
        assertThat(count("select count(*) from activities where tenant_id = ?", tenant))
                .isZero();
    }

    private static String soon(int hours) {
        return Instant.now()
                .plus(hours, ChronoUnit.HOURS)
                .truncatedTo(ChronoUnit.MILLIS)
                .toString();
    }

    private static String manyEmails(int count) {
        return java.util.stream.IntStream.range(0, count)
                .mapToObj(i -> "\"p" + i + "@example.com\"")
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    private static ResultMatcher code(String code) {
        return jsonPath("$.code").value(code);
    }

    private String activityTypeOf(String meetingId) {
        return jdbcClient
                .sql("select type from activities where meeting_id = ?")
                .param(UUID.fromString(meetingId))
                .query(String.class)
                .single();
    }

    /** The JSON of a new meeting without its closing brace, so a test can add fields. */
    private static String body(String customerId, String title, String type, int minutes, String startsAt) {
        return "{\"customerId\":\"" + customerId + "\",\"title\":\"" + title + "\",\"type\":\"" + type
                + "\",\"startsAt\":\"" + startsAt + "\",\"durationMinutes\":" + minutes;
    }

    private ResultActions plan(
            Session session, String recordKey, String recordId, String title, String type, int minutes, String startsAt)
            throws Exception {
        return send(
                session,
                "{\"" + recordKey + "\":\"" + recordId + "\",\"title\":\"" + title + "\",\"type\":\"" + type
                        + "\",\"startsAt\":\"" + startsAt + "\",\"durationMinutes\":" + minutes + "}");
    }

    private ResultActions send(Session session, String json) throws Exception {
        return mockMvc.perform(session.json(post("/api/v1/meetings"), json));
    }

    private ResultActions update(
            Session session, String id, String title, String type, int minutes, int version, String attendees)
            throws Exception {
        return mockMvc.perform(session.json(
                put("/api/v1/meetings/" + id),
                "{\"title\":\"" + title + "\",\"type\":\"" + type + "\",\"startsAt\":\"" + soon(5)
                        + "\",\"durationMinutes\":" + minutes + ",\"attendees\":" + attendees + ",\"version\":"
                        + version + "}"));
    }

    private ResultActions saveResult(Session session, String id, String content, int version) throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/meetings/" + id + "/result"),
                "{\"content\":\"" + content + "\",\"version\":" + version + "}"));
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

    private String project(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/projects"), "{\"customerId\":\"" + customerId + "\",\"name\":\"" + name + "\"}")));
    }

    private long count(String sql, UUID tenant) {
        return jdbcClient.sql(sql).param(tenant).query(Long.class).single();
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
