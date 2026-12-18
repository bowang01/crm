package nz.co.fernwork.crm.settings.lifecyclestage;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
class LifecycleStageApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void everyMemberReadsTheStagesButOnlySettingsManagersSeeCounts() throws Exception {
        UUID tenant = testData.createTenant("Stage Reader Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        mockMvc.perform(admin.as(get("/api/v1/lifecycle-stages?kind=LEAD")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name")
                        .value(contains("New", "Contacted", "Quoted", "Negotiation", "Won", "Lost", "Disqualified")))
                .andExpect(jsonPath("$[2].needsQuote").value(true))
                .andExpect(jsonPath("$[4].outcome").value("WON"))
                .andExpect(jsonPath("$[0].outcome").doesNotExist())
                .andExpect(jsonPath("$[0].recordCount").value(0));
        mockMvc.perform(rep.as(get("/api/v1/lifecycle-stages?kind=LEAD")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[0].recordCount").doesNotExist())
                .andExpect(jsonPath("$[0].inUse").doesNotExist());
    }

    @Test
    void savingRenamesSwapsReordersAddsAndDeletesInOneGo() throws Exception {
        UUID tenant = testData.createTenant("Stage Editor Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        List<Map<String, Object>> stages = read(admin, "LEAD");
        // New, Contacted, Quoted, Negotiation | Won, Lost, Disqualified
        List<String> items = new ArrayList<>();
        items.add(item(stages.get(0), "New", "gray", false));
        items.add(item(stages.get(3), "Contacted", "orange", false)); // was Negotiation
        items.add(item(stages.get(1), "Negotiation", "cyan", false)); // was Contacted
        items.add("{\"name\":\"Site visit\",\"color\":\"grape\",\"needsQuote\":false,\"version\":0}");
        items.add(item(stages.get(4), "Ignored", "blue", false)); // fixed: only the colour counts
        // Quoted is deleted; Lost and Disqualified are left out but stay

        mockMvc.perform(admin.json(put("/api/v1/lifecycle-stages?kind=LEAD"), body(items, List.of(stages.get(2)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name")
                        .value(contains(
                                "New", "Contacted", "Negotiation", "Site visit", "Won", "Lost", "Disqualified")))
                .andExpect(jsonPath("$[*].position").value(contains(1, 2, 3, 4, 5, 6, 7)))
                .andExpect(jsonPath("$[1].id").value(stages.get(3).get("id")))
                .andExpect(jsonPath("$[1].color").value("orange"))
                .andExpect(jsonPath("$[4].color").value("blue"));
    }

    @Test
    void namesAreUniqueWithCaseIgnoredAlsoAgainstFixedStages() throws Exception {
        UUID tenant = testData.createTenant("Stage Names Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        List<Map<String, Object>> stages = read(admin, "LEAD");

        String clash = body(List.of(
                item(stages.get(0), "New", "gray", false),
                item(stages.get(1), "Contacted", "cyan", false),
                item(stages.get(2), "Quoted", "blue", true),
                item(stages.get(3), "Negotiation", "yellow", false),
                newItem("WON")));
        mockMvc.perform(admin.json(put("/api/v1/lifecycle-stages?kind=LEAD"), clash))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NAME_TAKEN"));
    }

    @Test
    void aStageInUseCannotBeDeleted() throws Exception {
        UUID tenant = testData.createTenant("Stage In Use Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        List<Map<String, Object>> stages = read(admin, "CUSTOMER");
        // Prospect is the status of new customers in tenant_settings
        String body = body(
                List.of(item(stages.get(1), "Active", "green", false), item(stages.get(2), "Past", "gray", false)),
                List.of(stages.get(0)));

        mockMvc.perform(admin.json(put("/api/v1/lifecycle-stages?kind=CUSTOMER"), body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
        mockMvc.perform(admin.as(get("/api/v1/lifecycle-stages?kind=CUSTOMER")))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].inUse").value(true))
                .andExpect(jsonPath("$[2].inUse").value(false));
    }

    @Test
    void aStageUsedByACustomerCannotBeDeletedAndOtherTenantsDoNotCount() throws Exception {
        UUID tenantA = testData.createTenant("Stage Count A");
        UUID tenantB = testData.createTenant("Stage Count B");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        List<Map<String, Object>> stagesA = read(adminA, "CUSTOMER");
        Map<String, Object> pastOfA = stagesA.get(2);
        addCustomer(tenantA, adminA.userId(), UUID.fromString((String) pastOfA.get("id")));
        UUID pastOfB = UUID.fromString((String) read(adminB, "CUSTOMER").get(2).get("id"));
        addCustomer(tenantB, adminB.userId(), pastOfB);
        addCustomer(tenantB, adminB.userId(), pastOfB);

        mockMvc.perform(adminA.as(get("/api/v1/lifecycle-stages?kind=CUSTOMER")))
                .andExpect(jsonPath("$[2].recordCount").value(1))
                .andExpect(jsonPath("$[2].inUse").value(true));
        String body = body(
                List.of(
                        item(stagesA.get(0), "Prospect", "blue", false),
                        item(stagesA.get(1), "Active", "green", false)),
                List.of(pastOfA));
        mockMvc.perform(adminA.json(put("/api/v1/lifecycle-stages?kind=CUSTOMER"), body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
    }

    @Test
    void aStageAddedSinceTheListWasReadIsNotDeletedSilently() throws Exception {
        UUID tenant = testData.createTenant("Stage Stale List Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        List<Map<String, Object>> stages = read(admin, "PROJECT");
        // Planned, In progress, On hold | Completed; another admin adds a status meanwhile
        mockMvc.perform(admin.json(
                        put("/api/v1/lifecycle-stages?kind=PROJECT"),
                        body(List.of(
                                item(stages.get(0), "Planned", "gray", false),
                                item(stages.get(1), "In progress", "blue", false),
                                item(stages.get(2), "On hold", "yellow", false),
                                newItem("Snagging")))))
                .andExpect(status().isOk());

        String stale = body(List.of(
                item(read(admin, "PROJECT").get(0), "Planned", "gray", false),
                item(read(admin, "PROJECT").get(1), "In progress", "blue", false),
                item(read(admin, "PROJECT").get(2), "On hold", "yellow", false)));
        mockMvc.perform(admin.json(put("/api/v1/lifecycle-stages?kind=PROJECT"), stale))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
    }

    @Test
    void aStaleVersionIsRefused() throws Exception {
        UUID tenant = testData.createTenant("Stage Version Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Map<String, Object> first = read(admin, "PROJECT").get(0);
        first.put("version", (Integer) first.get("version") + 1);

        mockMvc.perform(admin.json(
                        put("/api/v1/lifecycle-stages?kind=PROJECT"),
                        body(List.of(item(first, "Planned", "gray", false)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
    }

    @Test
    void withoutTheSettingsSwitchNothingChanges() throws Exception {
        UUID tenant = testData.createTenant("Stage Forbidden Ltd");
        Session manager = testSessions.signInNewMember(tenant, "Manager");

        mockMvc.perform(manager.json(put("/api/v1/lifecycle-stages?kind=LEAD"), body(List.of(newItem("Only")))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void anotherTenantsStageIsNotFound() throws Exception {
        UUID tenantA = testData.createTenant("Stage Tenant A");
        UUID tenantB = testData.createTenant("Stage Tenant B");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        Map<String, Object> stageOfA = read(adminA, "LEAD").get(0);

        mockMvc.perform(adminB.json(
                        put("/api/v1/lifecycle-stages?kind=LEAD"),
                        body(List.of(item(stageOfA, "Taken over", "red", false)))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(adminA.as(get("/api/v1/lifecycle-stages?kind=LEAD")))
                .andExpect(jsonPath("$[0].name").value("New"));
    }

    @Test
    void invalidRequestsListTheFields() throws Exception {
        UUID tenant = testData.createTenant("Stage Validation Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(
                        put("/api/v1/lifecycle-stages?kind=LEAD"),
                        "{\"stages\":[{\"name\":\"\",\"color\":\"pink\",\"needsQuote\":false,\"version\":0}],"
                                + "\"deleted\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(2));
        mockMvc.perform(admin.json(
                        put("/api/v1/lifecycle-stages?kind=LEAD"),
                        "{\"stages\":[{\"name\":\"New\",\"color\":\"gray\",\"needsQuote\":false,\"version\":0}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("deleted"));
        mockMvc.perform(admin.as(get("/api/v1/lifecycle-stages?kind=OTHER"))).andExpect(status().isBadRequest());
    }

    /** A customer at the status; a customer with a status needs an owner. */
    private void addCustomer(UUID tenant, UUID owner, UUID stageId) {
        UUID source = jdbcClient
                .sql("select id from lead_sources where tenant_id = ? limit 1")
                .param(tenant)
                .query(UUID.class)
                .single();
        jdbcClient
                .sql("insert into customers (id, tenant_id, name, source_id, stage_id, owner_id, privacy_notice_status)"
                        + " values (gen_random_uuid(), ?, 'Test Customer', ?, ?, ?, 'NOT_REQUIRED')")
                .params(tenant, source, stageId, owner)
                .update();
    }

    private List<Map<String, Object>> read(Session session, String kind) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/lifecycle-stages?kind=" + kind)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$");
    }

    private static String item(Map<String, Object> stage, String name, String color, boolean needsQuote) {
        return "{\"id\":\"%s\",\"name\":\"%s\",\"color\":\"%s\",\"needsQuote\":%s,\"version\":%s}"
                .formatted(stage.get("id"), name, color, needsQuote, stage.get("version"));
    }

    private static String newItem(String name) {
        return "{\"name\":\"%s\",\"color\":\"gray\",\"needsQuote\":false,\"version\":0}".formatted(name);
    }

    private static String body(List<String> items) {
        return body(items, List.of());
    }

    private static String body(List<String> items, List<Map<String, Object>> deleted) {
        List<String> deletedItems = deleted.stream()
                .map(stage -> "{\"id\":\"%s\",\"version\":%s}".formatted(stage.get("id"), stage.get("version")))
                .toList();
        return "{\"stages\":[" + String.join(",", items) + "],\"deleted\":[" + String.join(",", deletedItems) + "]}";
    }
}
