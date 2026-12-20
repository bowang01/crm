package nz.co.fernwork.crm.compliance.privacyrequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Privacy requests about a person also cover their enquiries in the pool (docs/domain-model.md). */
@IntegrationTest
class PoolPrivacyApiTests {

    private static final String EMAIL = "aroha@example.co.nz";
    private static final AtomicInteger NEXT_ADDRESS = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    private record World(
            UUID tenant, Session admin, String customerId, String websiteId, String websiteKey, UUID otherTenant) {}

    @Test
    void anExportListsTheEnquiriesOfThePersonByEmailPhoneAndLead() throws Exception {
        World world = world("Pool Privacy Export Ltd");
        String requestId = request(world, "ACCESS");

        byte[] zip = mockMvc.perform(world.admin().as(get("/api/v1/privacy-requests/" + requestId + "/export")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        String json = dataJson(zip);
        List<String> names = JsonPath.read(json, "$.poolEnquiries[*].name");
        assertThat(names).containsExactlyInAnyOrder("By email", "By phone", "By lead");
        // The rows hold what was sent, and nothing of other tenants
        assertThat((List<?>) JsonPath.read(json, "$.poolEnquiries[?(@.name=='Somebody else')]"))
                .isEmpty();
        assertThat((List<?>) JsonPath.read(json, "$.poolEnquiries[?(@.name=='Other tenant')]"))
                .isEmpty();
        java.util.Map<String, Object> first = JsonPath.read(json, "$.poolEnquiries[0]");
        assertThat(first.keySet()).doesNotContain("tenant_id", "version");
    }

    @Test
    void aCorrectionReplacesTheDetailsOnTheEnquiriesOfThePersonOnly() throws Exception {
        World world = world("Pool Privacy Correct Ltd");
        String requestId = request(world, "CORRECTION");

        mockMvc.perform(world.admin()
                        .json(
                                post("/api/v1/privacy-requests/" + requestId + "/correction"),
                                "{\"name\":\" Aroha Jones \",\"phone\":\"09 555 0000\","
                                        + "\"email\":\"aroha.jones@example.co.nz\"}"))
                .andExpect(status().isOk());

        assertThat(count(
                        world.tenant(),
                        "name = 'Aroha Jones' and email = 'aroha.jones@example.co.nz'" + " and phone = '09 555 0000'"))
                .isEqualTo(3);
        assertThat(count(world.tenant(), "name = 'Somebody else' and email = 'mere@example.co.nz'"))
                .isEqualTo(1);
        assertThat(count(world.otherTenant(), "name = 'Other tenant' and email = '" + EMAIL + "'"))
                .isEqualTo(1);
    }

    @Test
    void aPurgeDeletesTheEnquiriesOfThePersonAndLeavesOthersAlone() throws Exception {
        World world = world("Pool Privacy Purge Ltd");
        String requestId = request(world, "PURGE");

        mockMvc.perform(world.admin()
                        .json(post("/api/v1/privacy-requests/" + requestId + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isOk());

        assertThat(count(world.tenant(), "true")).isEqualTo(1);
        assertThat(count(world.tenant(), "name = 'Somebody else'")).isEqualTo(1);
        assertThat(count(world.otherTenant(), "name = 'Other tenant'")).isEqualTo(1);
        assertThat(jdbcClient
                        .sql("select count(*) from customers where tenant_id = ?")
                        .param(world.tenant())
                        .query(Long.class)
                        .single())
                .isZero();
    }

    /** Aroha, three of her enquiries (email, phone, lead), one of somebody else, and Aroha's email in another tenant. */
    private World world(String tenantName) throws Exception {
        UUID tenant = testData.createTenant(tenantName);
        UUID otherTenant = testData.createTenant(tenantName + " Other");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session otherAdmin = testSessions.signInNewMember(otherTenant, "Admin");
        String customerId = createdId(mockMvc.perform(admin.json(
                post("/api/v1/customers"),
                "{\"name\":\"Aroha Smith\",\"email\":\"" + EMAIL + "\",\"phone\":\"021 555 1234\",\"sourceId\":\""
                        + idByName(admin, "/api/v1/lead-sources?pageSize=100", "Email") + "\",\"ownerId\":\""
                        + admin.userId() + "\"}")));
        String[] website = website(admin, "Pool site");
        String[] otherWebsite = website(otherAdmin, "Pool site");

        send(website[1], "{\"name\":\"By email\",\"email\":\"AROHA@example.co.nz\"}");
        send(website[1], "{\"name\":\"By phone\",\"email\":\"phone@example.co.nz\",\"phone\":\"(021) 555-1234\"}");
        send(website[1], "{\"name\":\"By lead\",\"email\":\"lead@example.co.nz\"}");
        send(website[1], "{\"name\":\"Somebody else\",\"email\":\"mere@example.co.nz\",\"phone\":\"09 111 2222\"}");
        send(otherWebsite[1], "{\"name\":\"Other tenant\",\"email\":\"" + EMAIL + "\"}");

        // The third enquiry is taken into a lead of Aroha, so it belongs to her whatever it says
        String byLead = poolId(admin, "By lead");
        mockMvc.perform(admin.json(
                        post("/api/v1/leads"),
                        "{\"name\":\"Deck\",\"enquiryTypeId\":\""
                                + idByName(admin, "/api/v1/enquiry-types?pageSize=100", "Installation")
                                + "\",\"sourceId\":\"" + website[0] + "\",\"ownerId\":\"" + admin.userId()
                                + "\",\"customerId\":\"" + customerId + "\",\"poolEnquiryId\":\"" + byLead + "\"}"))
                .andExpect(status().isCreated());
        return new World(tenant, admin, customerId, website[0], website[1], otherTenant);
    }

    private String request(World world, String type) throws Exception {
        return createdId(mockMvc.perform(world.admin()
                .json(
                        post("/api/v1/privacy-requests"),
                        "{\"type\":\"" + type + "\",\"customerId\":\"" + world.customerId() + "\"}")));
    }

    /** The id and the intake key of a new website source. */
    private String[] website(Session admin, String name) throws Exception {
        String body = mockMvc.perform(admin.json(
                        post("/api/v1/lead-sources"),
                        "{\"name\":\"" + name + "\",\"kind\":\"WEBSITE\",\"thirdParty\":false}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return new String[] {JsonPath.read(body, "$.id"), JsonPath.read(body, "$.intakeKey")};
    }

    private void send(String key, String json) throws Exception {
        int n = NEXT_ADDRESS.incrementAndGet();
        mockMvc.perform(post("/api/v1/public/enquiries/" + key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json)
                        .with(request -> {
                            request.setRemoteAddr("10.8." + (n / 250) + "." + (n % 250 + 1));
                            return request;
                        }))
                .andExpect(status().isAccepted());
    }

    private String poolId(Session admin, String name) throws Exception {
        String body = mockMvc.perform(admin.as(get("/api/v1/pool?pageSize=100")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(body, "$.items[?(@.name=='" + name + "')].id");
        return ids.get(0);
    }

    private long count(UUID tenant, String condition) {
        return jdbcClient
                .sql("select count(*) from pool_enquiries where tenant_id = ? and " + condition)
                .param(tenant)
                .query(Long.class)
                .single();
    }

    private static String dataJson(byte[] zip) throws Exception {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (entry.getName().equals("data.json")) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        throw new IllegalStateException("No data.json in the export");
    }

    private static String createdId(ResultActions result) throws Exception {
        String body =
                result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String idByName(Session session, String url, String name) throws Exception {
        String body = mockMvc.perform(session.as(get(url)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(body, "$.items[?(@.name == '" + name + "')].id");
        return ids.get(0);
    }
}
