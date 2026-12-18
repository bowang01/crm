package nz.co.fernwork.crm.settings.tenantsettings;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
class CustomerLifecycleSettingsApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Test
    void anAdminChoosesTheStatusesAndLabels() throws Exception {
        UUID tenant = testData.createTenant("Customer Lifecycle Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String past = stageId(admin, "CUSTOMER", 2);
        String active = stageId(admin, "CUSTOMER", 1);

        mockMvc.perform(admin.as(get("/api/v1/tenant-settings/customer-lifecycle")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newCustomerStageId").value(stageId(admin, "CUSTOMER", 0)))
                .andExpect(jsonPath("$.wonCustomerStageId").value(active))
                .andExpect(jsonPath("$.showReturnedLabel").value(true));
        mockMvc.perform(admin.json(put("/api/v1/tenant-settings/customer-lifecycle"), body(past, active, 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newCustomerStageId").value(past))
                .andExpect(jsonPath("$.showResurrectedLabel").value(false))
                .andExpect(jsonPath("$.version").value(1));
        // The version the change was based on is now old
        mockMvc.perform(admin.json(put("/api/v1/tenant-settings/customer-lifecycle"), body(past, active, 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
    }

    @Test
    void onlyCustomerStatusesOfTheOwnTenantAreAccepted() throws Exception {
        UUID tenantA = testData.createTenant("Customer Lifecycle A");
        UUID tenantB = testData.createTenant("Customer Lifecycle B");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        String leadStage = stageId(adminA, "LEAD", 0);
        String customerStageOfB = stageId(adminB, "CUSTOMER", 0);
        String customerStageOfA = stageId(adminA, "CUSTOMER", 0);

        mockMvc.perform(adminA.json(
                        put("/api/v1/tenant-settings/customer-lifecycle"), body(leadStage, customerStageOfA, 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(adminA.json(
                        put("/api/v1/tenant-settings/customer-lifecycle"), body(customerStageOfB, customerStageOfA, 0)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aSalesRepCannotChangeThem() throws Exception {
        UUID tenant = testData.createTenant("Customer Lifecycle Rep Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String first = stageId(rep, "CUSTOMER", 0);

        mockMvc.perform(rep.json(put("/api/v1/tenant-settings/customer-lifecycle"), body(first, first, 0)))
                .andExpect(status().isForbidden());
    }

    private String stageId(Session session, String kind, int index) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/lifecycle-stages?kind=" + kind)))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$[" + index + "].id");
    }

    private static String body(String newStage, String wonStage, int version) {
        return """
                {"newCustomerStageId":"%s","wonCustomerStageId":"%s","showReturnedLabel":true,
                 "showResurrectedLabel":false,"version":%d}""".formatted(newStage, wonStage, version);
    }
}
