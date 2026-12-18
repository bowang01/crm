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
class CompanyProfileApiTests {

    private static final String URL = "/api/v1/tenant-settings/profile";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Test
    void aNewTenantIsRegisteredForGstWithNoDetailsYet() throws Exception {
        UUID tenant = testData.createTenant("Profile Defaults Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        mockMvc.perform(rep.as(get(URL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Profile Defaults Ltd"))
                .andExpect(jsonPath("$.gstRegistered").value(true))
                .andExpect(jsonPath("$.gstNumber").doesNotExist())
                .andExpect(jsonPath("$.timeZone").value("Pacific/Auckland"))
                .andExpect(jsonPath("$.currency").value("NZD"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void anAdminRenamesTheBusinessAndFillsTheProfile() throws Exception {
        UUID tenant = testData.createTenant("Profile Rename Ltd");
        UUID other = testData.createTenant("Profile Other Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session adminOfOther = testSessions.signInNewMember(other, "Admin");

        mockMvc.perform(admin.json(put(URL), """
                        {"name":" Kauri Builders ","legalName":"Kauri Builders Limited","nzbn":"9429041234567",
                         "gstRegistered":true,"gstNumber":"123-456-789","address":"1 Queen Street, Auckland 1010",
                         "phone":"09 123 4567","email":"office@kauri.example","website":"",
                         "bankAccount":"12-3456-7890123-00","version":0}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Kauri Builders"))
                .andExpect(jsonPath("$.gstNumber").value("123-456-789"))
                .andExpect(jsonPath("$.website").doesNotExist())
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(admin.as(get("/api/v1/session")))
                .andExpect(jsonPath("$.currentTenant.name").value("Kauri Builders"));
        // The other tenant keeps its own name and profile
        mockMvc.perform(adminOfOther.as(get(URL)))
                .andExpect(jsonPath("$.name").value("Profile Other Ltd"))
                .andExpect(jsonPath("$.legalName").doesNotExist());
    }

    @Test
    void gstNumberIsNeededOnlyWhenRegistered() throws Exception {
        UUID tenant = testData.createTenant("Profile Gst Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(put(URL), "{\"name\":\"Gst Ltd\",\"gstRegistered\":true,\"version\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(admin.json(
                        put(URL),
                        "{\"name\":\"Gst Ltd\",\"gstRegistered\":false,\"gstNumber\":\"123456789\",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gstRegistered").value(false))
                .andExpect(jsonPath("$.gstNumber").doesNotExist());
    }

    @Test
    void invalidFieldsAreListed() throws Exception {
        UUID tenant = testData.createTenant("Profile Validation Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(put(URL), """
                        {"name":"","nzbn":"123","gstRegistered":true,"gstNumber":"12","email":"not an email",
                         "version":0}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(4));
    }

    @Test
    void aSaveOfOnlyTheNameStillRaisesTheVersion() throws Exception {
        UUID tenant = testData.createTenant("Profile Name Only Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(
                        put(URL), "{\"name\":\"Profile Name Only Ltd\",\"gstRegistered\":false,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        // Only the name changes; the settings row is not written by itself, yet its version goes up
        mockMvc.perform(admin.json(put(URL), "{\"name\":\"Renamed Ltd\",\"gstRegistered\":false,\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
        // Someone who opened the profile before the rename cannot put the old name back
        mockMvc.perform(
                        admin.json(
                                put(URL),
                                "{\"name\":\"Profile Name Only Ltd\",\"gstRegistered\":false,\"phone\":\"09 123 4567\",\"version\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        mockMvc.perform(admin.as(get(URL))).andExpect(jsonPath("$.name").value("Renamed Ltd"));
    }

    @Test
    void blankValuesClearFieldsAndOnlyWebAddressesAreWebsites() throws Exception {
        UUID tenant = testData.createTenant("Profile Website Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(
                        admin.json(
                                put(URL),
                                "{\"name\":\"Website Ltd\",\"gstRegistered\":false,\"nzbn\":\" \",\"website\":\"javascript:alert(1)\",\"version\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1));
        mockMvc.perform(
                        admin.json(
                                put(URL),
                                "{\"name\":\"Website Ltd\",\"gstRegistered\":false,\"nzbn\":\" \",\"website\":\"www.website.co.nz\",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nzbn").doesNotExist())
                .andExpect(jsonPath("$.website").value("www.website.co.nz"));
    }

    @Test
    void aStaleVersionIsRefusedAndTheNameIsKept() throws Exception {
        UUID tenant = testData.createTenant("Profile Stale Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(put(URL), "{\"name\":\"Stale Ltd\",\"gstRegistered\":false,\"version\":7}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        mockMvc.perform(admin.as(get(URL))).andExpect(jsonPath("$.name").value("Profile Stale Ltd"));
    }

    @Test
    void aSalesRepCannotChangeIt() throws Exception {
        UUID tenant = testData.createTenant("Profile Rep Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        mockMvc.perform(rep.json(put(URL), "{\"name\":\"Mine\",\"gstRegistered\":false,\"version\":0}"))
                .andExpect(status().isForbidden());
    }
}
