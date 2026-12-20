package nz.co.fernwork.crm.settings.leadsource;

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

@IntegrationTest
class LeadSourceApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void aNewTenantHasTheDefaultSourcesInPages() throws Exception {
        UUID tenant = testData.createTenant("Source Defaults Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        mockMvc.perform(rep.as(get("/api/v1/lead-sources?pageSize=2&page=2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.pageSize").value(2))
                .andExpect(jsonPath("$.items[*].name").value(contains("Phone enquiry", "Referral")))
                .andExpect(jsonPath("$.items[1].thirdParty").value(true))
                .andExpect(jsonPath("$.items[0].recordCount").doesNotExist())
                .andExpect(jsonPath("$.items[0].inUse").doesNotExist());
        mockMvc.perform(rep.as(get("/api/v1/lead-sources?pageSize=101")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void anAdminAddsEditsHidesAndDeletesASource() throws Exception {
        UUID tenant = testData.createTenant("Source Editor Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        String created = mockMvc.perform(admin.json(
                        post("/api/v1/lead-sources"),
                        "{\"name\":\" Trade show \",\"kind\":\"MANUAL\",\"thirdParty\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Trade show"))
                .andExpect(jsonPath("$.thirdParty").value(true))
                .andExpect(jsonPath("$.inUse").value(false))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.recordCount").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = JsonPath.read(created, "$.id");

        mockMvc.perform(admin.json(
                        put("/api/v1/lead-sources/" + id),
                        "{\"name\":\"Trade shows\",\"thirdParty\":false,\"active\":false,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Trade shows"))
                .andExpect(jsonPath("$.kind").value("MANUAL"))
                .andExpect(jsonPath("$.thirdParty").value(false))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(admin.as(get("/api/v1/lead-sources?active=false")))
                .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(admin.as(delete("/api/v1/lead-sources/" + id))).andExpect(status().isNoContent());
        mockMvc.perform(admin.as(get("/api/v1/lead-sources")))
                .andExpect(jsonPath("$.total").value(5));
    }

    @Test
    void websiteAndPlatformSourcesGetAnIntakeKeyForSettingsManagersOnly() throws Exception {
        UUID tenant = testData.createTenant("Source Kinds Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        String created = mockMvc.perform(admin.json(
                        post("/api/v1/lead-sources"),
                        "{\"name\":\"Builderscrack\",\"kind\":\"PLATFORM\",\"thirdParty\":false}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("PLATFORM"))
                .andExpect(jsonPath("$.thirdParty").value(true))
                .andExpect(jsonPath("$.intakeKey").isString())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = JsonPath.read(created, "$.id");
        String key = JsonPath.read(created, "$.intakeKey");

        // A manual source has no key, and a rep never sees one
        mockMvc.perform(admin.as(get("/api/v1/lead-sources?pageSize=100")))
                .andExpect(jsonPath("$.items[?(@.kind=='MANUAL')].intakeKey").isEmpty());
        mockMvc.perform(rep.as(get("/api/v1/lead-sources?pageSize=100")))
                .andExpect(jsonPath("$.items[?(@.id=='" + id + "')].intakeKey").isEmpty());

        // Replacing the key makes a new one; a manual source cannot have one
        String replaced = mockMvc.perform(
                        admin.json(post("/api/v1/lead-sources/" + id + "/intake-key"), "{\"version\":0}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        org.assertj.core.api.Assertions.assertThat((String) JsonPath.read(replaced, "$.intakeKey"))
                .isNotEqualTo(key);
        mockMvc.perform(rep.json(post("/api/v1/lead-sources/" + id + "/intake-key"), "{\"version\":1}"))
                .andExpect(status().isForbidden());
        List<String> manualIds = JsonPath.read(
                mockMvc.perform(admin.as(get("/api/v1/lead-sources?pageSize=100")))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.items[?(@.kind=='MANUAL')].id");
        mockMvc.perform(admin.json(post("/api/v1/lead-sources/" + manualIds.get(0) + "/intake-key"), "{\"version\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void namesAreUniqueWithCaseIgnored() throws Exception {
        UUID tenant = testData.createTenant("Source Names Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(
                        post("/api/v1/lead-sources"), "{\"name\":\"email\",\"kind\":\"MANUAL\",\"thirdParty\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NAME_TAKEN"));
    }

    @Test
    void aSourceInUseCanOnlyBeHidden() throws Exception {
        UUID tenant = testData.createTenant("Source In Use Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String id = firstSourceId(admin);
        jdbcClient
                .sql("insert into customers (id, tenant_id, name, source_id, privacy_notice_status)"
                        + " values (gen_random_uuid(), ?, 'Test Customer', ?, 'NOT_REQUIRED')")
                .params(tenant, UUID.fromString(id))
                .update();

        mockMvc.perform(admin.as(delete("/api/v1/lead-sources/" + id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
        mockMvc.perform(admin.as(get("/api/v1/lead-sources")))
                .andExpect(jsonPath("$.items[0].inUse").value(true))
                .andExpect(jsonPath("$.items[0].recordCount").value(1));
    }

    @Test
    void aSalesRepCannotChangeSources() throws Exception {
        UUID tenant = testData.createTenant("Source Rep Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        mockMvc.perform(rep.json(
                        post("/api/v1/lead-sources"), "{\"name\":\"Flyer\",\"kind\":\"MANUAL\",\"thirdParty\":false}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(rep.as(delete("/api/v1/lead-sources/" + firstSourceId(rep))))
                .andExpect(status().isForbidden());
    }

    @Test
    void anotherTenantsSourceIsNotFound() throws Exception {
        UUID tenantA = testData.createTenant("Source Tenant A");
        UUID tenantB = testData.createTenant("Source Tenant B");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        String sourceOfA = firstSourceId(adminA);

        mockMvc.perform(adminB.json(
                        put("/api/v1/lead-sources/" + sourceOfA),
                        "{\"name\":\"Mine now\",\"thirdParty\":false,\"active\":true,\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(delete("/api/v1/lead-sources/" + sourceOfA))).andExpect(status().isNotFound());
        mockMvc.perform(adminA.as(get("/api/v1/lead-sources")))
                .andExpect(jsonPath("$.total").value(5));
    }

    @Test
    void invalidRequestsListTheFields() throws Exception {
        UUID tenant = testData.createTenant("Source Validation Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(post("/api/v1/lead-sources"), "{\"name\":\"\",\"thirdParty\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    private String firstSourceId(Session session) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/lead-sources")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$.items[0].id");
    }
}
