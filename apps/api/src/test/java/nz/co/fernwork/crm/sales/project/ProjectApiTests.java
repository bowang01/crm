package nz.co.fernwork.crm.sales.project;

import static org.assertj.core.api.Assertions.assertThat;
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
class ProjectApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void aProjectOnItsOwnBelongsToTheOwnerOfTheCustomerWhoeverCreatesIt() throws Exception {
        UUID tenant = testData.createTenant("Project Own Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Aroha Smith", rep.userId());

        // The admin creates it on the customer of the rep; the rep owns it and the first status is its status
        String projectId = createdId(mockMvc.perform(admin.json(
                post("/api/v1/projects"),
                "{\"customerId\":\"" + customerId + "\",\"name\":\" Garden wall \",\"amount\":1250.50,"
                        + "\"startDate\":\"2027-01-10\",\"dueDate\":\"2027-02-01\"}")));

        mockMvc.perform(rep.as(get("/api/v1/projects/" + projectId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Garden wall"))
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.customer.id").value(customerId))
                .andExpect(jsonPath("$.customer.name").value("Aroha Smith"))
                .andExpect(jsonPath("$.stage.name").value("Planned"))
                .andExpect(jsonPath("$.stage.completed").value(false))
                .andExpect(jsonPath("$.amount").value(1250.5))
                .andExpect(jsonPath("$.completedAt").doesNotExist())
                .andExpect(jsonPath("$.leadId").doesNotExist());
        // Not for another owner
        mockMvc.perform(admin.json(
                        post("/api/v1/projects"),
                        "{\"customerId\":\"" + customerId + "\",\"name\":\"X\",\"ownerId\":\"" + admin.userId()
                                + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        // The due date cannot be before the start date
        mockMvc.perform(admin.json(
                        post("/api/v1/projects"),
                        "{\"customerId\":\"" + customerId
                                + "\",\"name\":\"X\",\"startDate\":\"2027-02-01\",\"dueDate\":\"2027-01-01\"}"))
                .andExpect(status().isBadRequest());
        // The creation did not change the customer status
        assertThat(count("""
                        select count(*) from customers customer
                        join tenant_settings settings on settings.tenant_id = customer.tenant_id
                        where customer.tenant_id = ? and customer.stage_id = settings.won_customer_stage_id
                        """, tenant)).isZero();
    }

    @Test
    void aProjectForAnEnquiryOnlyCustomerNeedsAnOwnerWhoThenOwnsTheCustomer() throws Exception {
        UUID tenant = testData.createTenant("Project Enquiry Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Mere Walker", null);

        mockMvc.perform(rep.json(
                        post("/api/v1/projects"), "{\"customerId\":\"" + customerId + "\",\"name\":\"Fence\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(rep.json(
                        post("/api/v1/projects"),
                        "{\"customerId\":\"" + customerId + "\",\"name\":\"Fence\",\"ownerId\":\"" + rep.userId()
                                + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()));

        mockMvc.perform(rep.as(get("/api/v1/customers/" + customerId)))
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.enquiryOnly").value(false));
    }

    @Test
    void aProjectMovesToAnyStatusAndCompletedSetsTheCompletionTime() throws Exception {
        UUID tenant = testData.createTenant("Project Stage Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String projectId = project(rep, "Deck", customer(rep, "Hemi Ngata", rep.userId()));

        // Straight to the last status, skipping the ones between
        move(rep, projectId, "Completed", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.completed").value(true))
                .andExpect(jsonPath("$.completedAt").exists())
                .andExpect(jsonPath("$.version").value(1));
        // Back to an earlier one clears the completion time
        move(rep, projectId, "In progress", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.completed").value(false))
                .andExpect(jsonPath("$.completedAt").doesNotExist());
        // The same status, an old version and a status of nobody are refused
        move(rep, projectId, "In progress", 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        move(rep, projectId, "Completed", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        mockMvc.perform(rep.json(
                        put("/api/v1/projects/" + projectId + "/stage"),
                        "{\"stageId\":\"" + UUID.randomUUID() + "\",\"version\":2}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aProjectIsEditedWithItsVersion() throws Exception {
        UUID tenant = testData.createTenant("Project Edit Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String projectId = project(rep, "Deck", customer(rep, "Hemi Ngata", rep.userId()));

        mockMvc.perform(rep.json(
                        put("/api/v1/projects/" + projectId),
                        "{\"name\":\"Deck and rail\",\"siteAddress\":\"1 Queen St\",\"amount\":900,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Deck and rail"))
                .andExpect(jsonPath("$.siteAddress").value("1 Queen St"))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(rep.json(put("/api/v1/projects/" + projectId), "{\"name\":\"Late\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        mockMvc.perform(rep.json(put("/api/v1/projects/" + projectId), "{\"name\":\" \",\"version\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void theListSearchesFiltersAndPagesAndTheBoardGroupsByStatus() throws Exception {
        UUID tenant = testData.createTenant("Project List Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Kiri Tane", rep.userId());
        String deck = project(rep, "Deck", customerId);
        project(rep, "Fence", customerId);
        move(rep, deck, "Completed", 0).andExpect(status().isOk());

        mockMvc.perform(rep.as(get("/api/v1/projects?pageSize=1&sort=NAME&direction=ASC")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Deck"))
                .andExpect(jsonPath("$.items[0].customer.name").value("Kiri Tane"));
        mockMvc.perform(rep.as(get("/api/v1/projects?q=kiri&state=UNFINISHED")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Fence"));
        mockMvc.perform(rep.as(get("/api/v1/projects?state=COMPLETED&customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Deck"));
        mockMvc.perform(rep.as(get("/api/v1/projects?q=nobody")))
                .andExpect(jsonPath("$.total").value(0));

        mockMvc.perform(rep.as(get("/api/v1/projects/board")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns.length()").value(4))
                .andExpect(jsonPath("$.columns[0].stage.name").value("Planned"))
                .andExpect(jsonPath("$.columns[0].count").value(1))
                .andExpect(jsonPath("$.columns[0].items[0].name").value("Fence"))
                .andExpect(jsonPath("$.columns[3].stage.completed").value(true))
                .andExpect(jsonPath("$.columns[3].count").value(1))
                .andExpect(jsonPath("$.columns[3].items[0].name").value("Deck"));
        // Completed long ago: gone from the board, still in the list
        jdbcClient
                .sql("update projects set completed_at = now() - interval '40 days' where tenant_id = ? and id = ?")
                .params(tenant, UUID.fromString(deck))
                .update();
        mockMvc.perform(rep.as(get("/api/v1/projects/board")))
                .andExpect(jsonPath("$.columns[3].count").value(0));
        mockMvc.perform(rep.as(get("/api/v1/projects?state=COMPLETED")))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void membersSeeOnlyTheProjectsWithinTheirScopeAndOtherTenantsSeeNone() throws Exception {
        UUID tenant = testData.createTenant("Project Scope Ltd");
        UUID other = testData.createTenant("Project Scope Other Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String projectId = project(rep, "Deck", customer(rep, "Aroha Smith", rep.userId()));

        for (Session outsider : List.of(colleague, stranger)) {
            mockMvc.perform(outsider.as(get("/api/v1/projects/" + projectId)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
            mockMvc.perform(outsider.as(get("/api/v1/projects")))
                    .andExpect(jsonPath("$.total").value(0));
            mockMvc.perform(outsider.json(put("/api/v1/projects/" + projectId), "{\"name\":\"Mine\",\"version\":0}"))
                    .andExpect(status().isNotFound());
            move(outsider, projectId, "Completed", 0).andExpect(status().isNotFound());
        }
        // Nobody outside the tenant can create a project on its customers either
        mockMvc.perform(stranger.json(
                        post("/api/v1/projects"),
                        "{\"customerId\":\"" + customer(rep, "Other", rep.userId()) + "\",\"name\":\"X\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(admin.as(get("/api/v1/projects")))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void aCustomerWithAnUnfinishedProjectCannotBeDeletedUntilItIsCompleted() throws Exception {
        UUID tenant = testData.createTenant("Project Delete Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Aroha Smith", admin.userId());
        String projectId = project(admin, "Deck", customerId);

        mockMvc.perform(admin.as(delete("/api/v1/customers/" + customerId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_HAS_OPEN_WORK"));
        move(admin, projectId, "Completed", 0).andExpect(status().isOk());
        mockMvc.perform(admin.as(delete("/api/v1/customers/" + customerId))).andExpect(status().isNoContent());
        mockMvc.perform(admin.as(get("/api/v1/projects/" + projectId))).andExpect(status().isNotFound());
    }

    @Test
    void theSearchFindsAProjectByTheNameOfItsCustomerAlsoAfterTheCustomerWentToAColleague() throws Exception {
        UUID tenant = testData.createTenant("Project Search Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Kiri Tane", rep.userId());
        project(rep, "Deck", customerId);
        // The customer is handed over; the project stays with the rep
        jdbcClient
                .sql("update customers set owner_id = ?, team_id = null where tenant_id = ? and id = ?")
                .params(admin.userId(), tenant, UUID.fromString(customerId))
                .update();

        mockMvc.perform(rep.as(get("/api/v1/projects?q=KIRI")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].customer.name").value("Kiri Tane"));
        mockMvc.perform(rep.as(get("/api/v1/projects?q=100%25")))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void invalidInputIsRefused() throws Exception {
        UUID tenant = testData.createTenant("Project Invalid Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Hemi Ngata", rep.userId());
        String projectId = project(rep, "Deck", customerId);
        String leadStage = idByName(rep, "/api/v1/lifecycle-stages?kind=LEAD", "$", "New");
        String type = idByName(rep, "/api/v1/enquiry-types?pageSize=100", "$.items", "Installation");

        // A negative amount, a name that is too long, a status of the lead kind
        mockMvc.perform(rep.json(
                        post("/api/v1/projects"),
                        "{\"customerId\":\"" + customerId + "\",\"name\":\"X\",\"amount\":-1}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.json(
                        post("/api/v1/projects"),
                        "{\"customerId\":\"" + customerId + "\",\"name\":\"" + "x".repeat(201) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.json(
                        put("/api/v1/projects/" + projectId + "/stage"),
                        "{\"stageId\":\"" + leadStage + "\",\"version\":0}"))
                .andExpect(status().isBadRequest());
        // Paging limits
        mockMvc.perform(rep.as(get("/api/v1/projects?page=0"))).andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/projects?pageSize=101"))).andExpect(status().isBadRequest());
        // A hidden enquiry type cannot be chosen anew, but stays on a project that has it
        mockMvc.perform(rep.json(
                        put("/api/v1/projects/" + projectId),
                        "{\"name\":\"Deck\",\"enquiryTypeId\":\"" + type + "\",\"version\":0}"))
                .andExpect(status().isOk());
        jdbcClient
                .sql("update enquiry_types set is_active = false where tenant_id = ? and id = ?")
                .params(tenant, UUID.fromString(type))
                .update();
        mockMvc.perform(rep.json(
                        put("/api/v1/projects/" + projectId),
                        "{\"name\":\"Deck 2\",\"enquiryTypeId\":\"" + type + "\",\"version\":1}"))
                .andExpect(status().isOk());
        mockMvc.perform(rep.json(
                        post("/api/v1/projects"),
                        "{\"customerId\":\"" + customerId + "\",\"name\":\"New\",\"enquiryTypeId\":\"" + type + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private ResultActions move(Session session, String projectId, String stageName, int version) throws Exception {
        return mockMvc.perform(session.json(
                put("/api/v1/projects/" + projectId + "/stage"),
                "{\"stageId\":\"" + stageId(session, stageName) + "\",\"version\":" + version + "}"));
    }

    private String stageId(Session session, String name) throws Exception {
        return idByName(session, "/api/v1/lifecycle-stages?kind=PROJECT", "$", name);
    }

    private String project(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/projects"), "{\"customerId\":\"" + customerId + "\",\"name\":\"" + name + "\"}")));
    }

    private String customer(Session session, String name, UUID ownerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/customers"),
                "{\"name\":\"" + name + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", "Email") + "\""
                        + (ownerId == null ? "" : ",\"ownerId\":\"" + ownerId + "\"") + "}")));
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
