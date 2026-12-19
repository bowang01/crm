package nz.co.fernwork.crm.tenancy.devdata;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** With the development seed password set, the sign-in page can list every member, signed out. */
@IntegrationTest
@TestPropertySource(properties = "crm.dev-seed.password=Dev-pass-1")
class DevAccountApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Test
    void listsMembersWithTheirBusinessRoleAndTeamAndTheSharedPassword() throws Exception {
        UUID tenant = testData.createTenant("Dev Accounts Ltd");
        String email = testData.uniqueEmail();
        testData.memberInTeam(tenant, testData.createUser(email), "Sales rep", "North");

        mockMvc.perform(get("/api/v1/dev/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.password").value("Dev-pass-1"))
                .andExpect(jsonPath("$.accounts[?(@.email == '" + email + "')].business")
                        .value("Dev Accounts Ltd"))
                .andExpect(jsonPath("$.accounts[?(@.email == '" + email + "')].role")
                        .value("Sales rep"))
                .andExpect(jsonPath("$.accounts[?(@.email == '" + email + "')].team")
                        .value("North"))
                .andExpect(jsonPath("$.accounts[?(@.email == '" + email + "')].active")
                        .value(true));
    }
}
