package nz.co.fernwork.crm.settings.quotepackage;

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
class QuotePackageApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Test
    void anAdminBuildsAStandardQuoteFromThePriceList() throws Exception {
        UUID tenant = testData.createTenant("Package Builder Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String labour = service(admin, "Labour", "85.50");
        String callOut = service(admin, "Call-out fee", "95");

        String created = mockMvc.perform(admin.json(
                        post("/api/v1/quote-packages"),
                        body("Heat pump install", line(callOut, "1"), line(labour, "2.5"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[*].serviceName").value(contains("Call-out fee", "Labour")))
                .andExpect(jsonPath("$.lines[1].lineTotal").value(213.75))
                .andExpect(jsonPath("$.totalExclGst").value(308.75))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = JsonPath.read(created, "$.id");

        // Only the lines change, and the version still goes up
        mockMvc.perform(admin.json(
                        put("/api/v1/quote-packages/" + id), body("Heat pump install", 0, line(labour, "3"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.totalExclGst").value(256.5))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(admin.json(
                        put("/api/v1/quote-packages/" + id), body("Heat pump install", 0, line(labour, "4"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        // The call-out fee is no longer used, so it can be deleted
        mockMvc.perform(admin.as(delete("/api/v1/services/" + callOut))).andExpect(status().isNoContent());

        mockMvc.perform(rep.as(get("/api/v1/quote-packages")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].lines[0].quantity").value(3));
        mockMvc.perform(admin.as(delete("/api/v1/quote-packages/" + id))).andExpect(status().isNoContent());
        mockMvc.perform(admin.as(get("/api/v1/quote-packages")))
                .andExpect(jsonPath("$.total").value(0));
        // Deleting the standard quote frees its services
        mockMvc.perform(admin.as(delete("/api/v1/services/" + labour))).andExpect(status().isNoContent());
    }

    @Test
    void aHiddenServiceStaysButCannotBeAdded() throws Exception {
        UUID tenant = testData.createTenant("Package Hidden Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String labour = service(admin, "Labour", "85");
        String tiling = service(admin, "Tiling", "65");
        String id = createPackage(admin, "Bathroom", line(labour, "8"));
        hide(admin, labour, "Labour");
        hide(admin, tiling, "Tiling");

        mockMvc.perform(admin.json(post("/api/v1/quote-packages"), body("Floor", line(tiling, "10"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(admin.json(
                        put("/api/v1/quote-packages/" + id), body("Bathroom", 0, line(labour, "8"), line(tiling, "4"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(put("/api/v1/quote-packages/" + id), body("Bathroom, small", 0, line(labour, "6"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].serviceActive").value(false));
    }

    @Test
    void aServiceMayAppearOnTwoLines() throws Exception {
        UUID tenant = testData.createTenant("Package Twice Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String labour = service(admin, "Labour", "80");

        mockMvc.perform(admin.json(
                        post("/api/v1/quote-packages"), body("Two visits", line(labour, "2"), line(labour, "1.5"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.totalExclGst").value(280));
    }

    @Test
    void namesAreUniqueWithCaseIgnored() throws Exception {
        UUID tenant = testData.createTenant("Package Names Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String labour = service(admin, "Labour", "85");
        createPackage(admin, "Bathroom", line(labour, "1"));

        mockMvc.perform(admin.json(post("/api/v1/quote-packages"), body("bathroom", line(labour, "1"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NAME_TAKEN"));
    }

    @Test
    void anotherTenantsStandardQuoteAndServicesAreOutOfReach() throws Exception {
        UUID tenantA = testData.createTenant("Package Tenant A");
        UUID tenantB = testData.createTenant("Package Tenant B");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        String serviceOfA = service(adminA, "Labour", "85");
        String serviceOfB = service(adminB, "Labour", "90");
        String packageOfA = createPackage(adminA, "Bathroom", line(serviceOfA, "1"));

        mockMvc.perform(adminB.json(post("/api/v1/quote-packages"), body("Copy", line(serviceOfA, "1"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(adminB.json(
                        put("/api/v1/quote-packages/" + packageOfA), body("Mine now", 0, line(serviceOfB, "1"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(delete("/api/v1/quote-packages/" + packageOfA)))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(get("/api/v1/quote-packages")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(adminA.as(get("/api/v1/quote-packages")))
                .andExpect(jsonPath("$.items[0].name").value("Bathroom"));
    }

    @Test
    void aSalesRepCannotChangeStandardQuotes() throws Exception {
        UUID tenant = testData.createTenant("Package Rep Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String labour = service(admin, "Labour", "85");
        String id = createPackage(admin, "Bathroom", line(labour, "1"));

        mockMvc.perform(rep.json(post("/api/v1/quote-packages"), body("Mine", line(labour, "1"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(rep.json(put("/api/v1/quote-packages/" + id), body("Mine", 0, line(labour, "1"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(rep.as(delete("/api/v1/quote-packages/" + id))).andExpect(status().isForbidden());
    }

    @Test
    void invalidRequestsListTheFields() throws Exception {
        UUID tenant = testData.createTenant("Package Validation Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String labour = service(admin, "Labour", "85");

        mockMvc.perform(admin.json(post("/api/v1/quote-packages"), "{\"name\":\"\",\"lines\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
        mockMvc.perform(admin.json(post("/api/v1/quote-packages"), body("Zero", line(labour, "0"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private String service(Session admin, String name, String price) throws Exception {
        String json = mockMvc.perform(
                        admin.json(post("/api/v1/services"), "{\"name\":\"" + name + "\",\"unitPrice\":" + price + "}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private void hide(Session admin, String serviceId, String name) throws Exception {
        mockMvc.perform(admin.json(
                        put("/api/v1/services/" + serviceId),
                        "{\"name\":\"" + name + "\",\"unitPrice\":1,\"active\":false,\"version\":0}"))
                .andExpect(status().isOk());
    }

    private String createPackage(Session admin, String name, String... lines) throws Exception {
        String json = mockMvc.perform(admin.json(post("/api/v1/quote-packages"), body(name, lines)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private static String line(String serviceId, String quantity) {
        return "{\"serviceId\":\"" + serviceId + "\",\"quantity\":" + quantity + "}";
    }

    private static String body(String name, String... lines) {
        return "{\"name\":\"" + name + "\",\"lines\":[" + String.join(",", lines) + "]}";
    }

    private static String body(String name, int version, String... lines) {
        return "{\"name\":\"" + name + "\",\"lines\":[" + String.join(",", lines) + "],\"version\":" + version + "}";
    }
}
