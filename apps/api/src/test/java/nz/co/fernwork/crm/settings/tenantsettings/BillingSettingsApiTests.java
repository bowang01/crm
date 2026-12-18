package nz.co.fernwork.crm.settings.tenantsettings;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class BillingSettingsApiTests {

    private static final String URL = "/api/v1/tenant-settings/billing";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Test
    void anAdminChangesTheNumberingAndTerms() throws Exception {
        UUID tenant = testData.createTenant("Billing Ltd");
        UUID other = testData.createTenant("Billing Other Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session adminOfOther = testSessions.signInNewMember(other, "Admin");

        mockMvc.perform(admin.as(get(URL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotePrefix").value("Q-"))
                .andExpect(jsonPath("$.nextQuoteNumber").value(1))
                .andExpect(jsonPath("$.quoteValidDays").value(30))
                .andExpect(jsonPath("$.invoicePrefix").value("INV-"))
                .andExpect(jsonPath("$.paymentDays").value(20));
        mockMvc.perform(admin.json(put(URL), body("KB/", 1001, 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotePrefix").value("KB/"))
                .andExpect(jsonPath("$.nextQuoteNumber").value(1001))
                .andExpect(jsonPath("$.quoteTerms").value("Valid for 14 days."))
                .andExpect(jsonPath("$.invoiceNote").doesNotExist())
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(admin.json(put(URL), body("KB/", 5, 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        mockMvc.perform(adminOfOther.as(get(URL)))
                .andExpect(jsonPath("$.quotePrefix").value("Q-"));
    }

    @Test
    void invalidFieldsAreListed() throws Exception {
        UUID tenant = testData.createTenant("Billing Validation Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(put(URL), body("Q 1", 0, 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void aSalesRepReadsButCannotChangeIt() throws Exception {
        UUID tenant = testData.createTenant("Billing Rep Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        mockMvc.perform(rep.as(get(URL))).andExpect(status().isOk());
        mockMvc.perform(rep.json(put(URL), body("Q-", 2, 0))).andExpect(status().isForbidden());
    }

    private static String body(String quotePrefix, int nextQuoteNumber, int version) {
        return """
                {"quotePrefix":"%s","nextQuoteNumber":%d,"quoteValidDays":14,"quoteTerms":" Valid for 14 days. ",
                 "invoicePrefix":"INV-","nextInvoiceNumber":1,"paymentDays":20,"invoiceNote":" ","version":%d}
                """.formatted(quotePrefix, nextQuoteNumber, version);
    }
}
