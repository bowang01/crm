package nz.co.fernwork.crm.settings.serviceitem;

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
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class ServiceItemApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Test
    void anAdminAddsEditsHidesAndDeletesAService() throws Exception {
        UUID tenant = testData.createTenant("Service Editor Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        String id = create(admin, " Labour ", "hour", "85.50");
        mockMvc.perform(
                        admin.json(
                                put("/api/v1/services/" + id),
                                "{\"name\":\"Labour, weekend\",\"unit\":\" \",\"unitPrice\":120,\"active\":false,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Labour, weekend"))
                .andExpect(jsonPath("$.unit").doesNotExist())
                .andExpect(jsonPath("$.unitPrice").value(120))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.inUse").value(false))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(admin.json(
                        put("/api/v1/services/" + id),
                        "{\"name\":\"Labour\",\"unitPrice\":1,\"active\":true,\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        mockMvc.perform(admin.as(get("/api/v1/services?active=false")))
                .andExpect(jsonPath("$.total").value(1));
        mockMvc.perform(admin.as(get("/api/v1/services?active=true")))
                .andExpect(jsonPath("$.total").value(0));

        mockMvc.perform(admin.as(delete("/api/v1/services/" + id))).andExpect(status().isNoContent());
        mockMvc.perform(admin.as(get("/api/v1/services")))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void theListIsSortedAndSearchedByName() throws Exception {
        UUID tenant = testData.createTenant("Service Search Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        create(admin, "Tiling", "m²", "65");
        create(admin, "Call-out fee", null, "95");
        create(admin, "100% wool carpet", "m²", "48.90");

        mockMvc.perform(admin.as(get("/api/v1/services")))
                .andExpect(jsonPath("$.items[*].name").value(contains("100% wool carpet", "Call-out fee", "Tiling")))
                .andExpect(jsonPath("$.items[0].unitPrice").value(48.9));
        mockMvc.perform(admin.as(get("/api/v1/services").param("search", "TIL")))
                .andExpect(jsonPath("$.items[*].name").value(contains("Tiling")));
        // % is taken literally, not as "anything"
        mockMvc.perform(admin.as(get("/api/v1/services").param("search", "0%")))
                .andExpect(jsonPath("$.items[*].name").value(contains("100% wool carpet")));
        // _ is taken literally too
        mockMvc.perform(admin.as(get("/api/v1/services").param("search", "l_")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(admin.as(get("/api/v1/services").param("search", "x".repeat(101))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void namesAreUniqueWithCaseIgnored() throws Exception {
        UUID tenant = testData.createTenant("Service Names Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        create(admin, "Labour", "hour", "85");

        mockMvc.perform(admin.json(post("/api/v1/services"), "{\"name\":\"LABOUR\",\"unitPrice\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NAME_TAKEN"));
    }

    @Test
    void aServiceInAStandardQuoteCanOnlyBeHidden() throws Exception {
        UUID tenant = testData.createTenant("Service In Use Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String id = create(admin, "Labour", "hour", "85");
        mockMvc.perform(admin.json(
                        post("/api/v1/quote-packages"),
                        "{\"name\":\"Small job\",\"lines\":[{\"serviceId\":\"" + id + "\",\"quantity\":2}]}"))
                .andExpect(status().isCreated());

        mockMvc.perform(admin.as(delete("/api/v1/services/" + id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
        mockMvc.perform(admin.as(get("/api/v1/services")))
                .andExpect(jsonPath("$.items[0].inUse").value(true))
                .andExpect(jsonPath("$.items[0].lineCount").value(1));
    }

    @Test
    void aSalesRepReadsThePriceListButCannotChangeIt() throws Exception {
        UUID tenant = testData.createTenant("Service Rep Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String id = create(admin, "Labour", "hour", "85");

        mockMvc.perform(rep.as(get("/api/v1/services")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unitPrice").value(85))
                .andExpect(jsonPath("$.items[0].inUse").doesNotExist());
        mockMvc.perform(rep.json(post("/api/v1/services"), "{\"name\":\"Mine\",\"unitPrice\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(rep.json(
                        put("/api/v1/services/" + id),
                        "{\"name\":\"Labour\",\"unitPrice\":1,\"active\":true,\"version\":0}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(rep.as(delete("/api/v1/services/" + id))).andExpect(status().isForbidden());
    }

    @Test
    void anotherTenantsServiceIsNotFound() throws Exception {
        UUID tenantA = testData.createTenant("Service Tenant A");
        UUID tenantB = testData.createTenant("Service Tenant B");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        String serviceOfA = create(adminA, "Labour", "hour", "85");

        mockMvc.perform(adminB.json(
                        put("/api/v1/services/" + serviceOfA),
                        "{\"name\":\"Mine now\",\"unitPrice\":1,\"active\":true,\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(delete("/api/v1/services/" + serviceOfA))).andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(get("/api/v1/services")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(adminA.as(get("/api/v1/services")))
                .andExpect(jsonPath("$.items[0].name").value("Labour"));
    }

    @Test
    void invalidRequestsListTheFields() throws Exception {
        UUID tenant = testData.createTenant("Service Validation Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(post("/api/v1/services"), "{\"name\":\"\",\"unitPrice\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
        mockMvc.perform(admin.json(post("/api/v1/services"), "{\"name\":\"Odd\",\"unitPrice\":1.005}"))
                .andExpect(status().isBadRequest());
    }

    private String create(Session admin, String name, String unit, String price) throws Exception {
        String unitJson = unit == null ? "" : ",\"unit\":\"" + unit + "\"";
        String json = mockMvc.perform(admin.json(
                        post("/api/v1/services"),
                        "{\"name\":\"" + name + "\"" + unitJson + ",\"unitPrice\":" + price + "}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$.id");
    }
}
