package nz.co.fernwork.crm.settings.enquirytype;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
class EnquiryTypeApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void aNewTenantHasTheDefaultTypesByName() throws Exception {
        UUID tenant = testData.createTenant("Type Defaults Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        mockMvc.perform(rep.as(get("/api/v1/enquiry-types")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].name")
                        .value(contains("Installation", "Maintenance", "Other", "Quote request", "Repair")))
                .andExpect(jsonPath("$.total").value(5));
    }

    @Test
    void anAdminAddsRenamesHidesAndDeletesAType() throws Exception {
        UUID tenant = testData.createTenant("Type Editor Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        String created = mockMvc.perform(admin.json(post("/api/v1/enquiry-types"), "{\"name\":\"Training\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = JsonPath.read(created, "$.id");

        mockMvc.perform(admin.json(
                        put("/api/v1/enquiry-types/" + id),
                        "{\"name\":\"Staff training\",\"active\":false,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Staff training"))
                .andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(admin.as(get("/api/v1/enquiry-types?active=true")))
                .andExpect(jsonPath("$.total").value(5));
        mockMvc.perform(admin.as(delete("/api/v1/enquiry-types/" + id))).andExpect(status().isNoContent());
        mockMvc.perform(admin.as(delete("/api/v1/enquiry-types/" + id))).andExpect(status().isNotFound());
    }

    @Test
    void renamingToATakenNameOrWithAStaleVersionIsRefused() throws Exception {
        UUID tenant = testData.createTenant("Type Names Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String id = firstTypeId(admin); // Installation

        mockMvc.perform(admin.json(
                        put("/api/v1/enquiry-types/" + id), "{\"name\":\"REPAIR\",\"active\":true,\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NAME_TAKEN"));
        mockMvc.perform(admin.json(
                        put("/api/v1/enquiry-types/" + id), "{\"name\":\"Fitting\",\"active\":true,\"version\":3}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
    }

    @Test
    void aTypeInUseCanOnlyBeHidden() throws Exception {
        UUID tenant = testData.createTenant("Type In Use Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String typeId = firstTypeId(admin);
        UUID sourceId = jdbcClient
                .sql("select id from lead_sources where tenant_id = ? limit 1")
                .param(tenant)
                .query(UUID.class)
                .single();
        jdbcClient
                .sql("insert into customers (id, tenant_id, name, source_id, enquiry_type_id, privacy_notice_status)"
                        + " values (gen_random_uuid(), ?, 'Test Customer', ?, ?, 'NOT_REQUIRED')")
                .params(tenant, sourceId, UUID.fromString(typeId))
                .update();

        mockMvc.perform(admin.as(delete("/api/v1/enquiry-types/" + typeId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
    }

    @Test
    void anotherTenantsTypeIsNotFoundAndAManagerCannotChangeTypes() throws Exception {
        UUID tenantA = testData.createTenant("Type Tenant A");
        UUID tenantB = testData.createTenant("Type Tenant B");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        Session managerA = testSessions.signInNewMember(tenantA, "Manager");
        String typeOfA = firstTypeId(adminA);

        mockMvc.perform(adminB.as(delete("/api/v1/enquiry-types/" + typeOfA))).andExpect(status().isNotFound());
        mockMvc.perform(managerA.json(post("/api/v1/enquiry-types"), "{\"name\":\"Audit\"}"))
                .andExpect(status().isForbidden());
    }

    private String firstTypeId(Session session) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/enquiry-types")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$.items[0].id");
    }
}
