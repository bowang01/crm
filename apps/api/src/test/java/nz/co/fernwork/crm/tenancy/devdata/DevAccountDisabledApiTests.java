package nz.co.fernwork.crm.tenancy.devdata;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import nz.co.fernwork.crm.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** Without the development seed password (production, CI) the endpoint answers, but gives nothing away. */
@IntegrationTest
class DevAccountDisabledApiTests {

    @Autowired
    MockMvc mockMvc;

    @Test
    void withoutTheSeedPasswordNobodyGetsAccountsOrAPassword() throws Exception {
        mockMvc.perform(get("/api/v1/dev/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accounts").isEmpty())
                .andExpect(jsonPath("$.password").doesNotExist());
    }
}
