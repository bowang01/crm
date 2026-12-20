package nz.co.fernwork.crm.pool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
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

@IntegrationTest
class PoolApiTests {

    /** Every request comes from its own address, because the intake limits one address to 10 a minute. */
    private static final AtomicInteger NEXT_ADDRESS = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void anEnquirySentFromAWebsiteWaitsInThePoolWithoutAnySession() throws Exception {
        UUID tenant = testData.createTenant("Pool Website Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Source website = createSource(newAdmin(tenant), "Our website", "WEBSITE", false);

        send(
                        website.key(),
                        "{\"name\":\" Aroha Smith \",\"email\":\"aroha@example.co.nz\",\"phone\":\"021 555 1234\","
                                + "\"company\":\"Kauri Ltd\",\"message\":\"Need a deck\",\"type\":\"repair\","
                                + "\"detail\":\"/contact\"}")
                .andExpect(status().isAccepted())
                .andExpect(result -> assertThat(result.getResponse().getHeaders("Set-Cookie"))
                        .noneMatch(c -> c.contains("crm_session")));

        mockMvc.perform(rep.as(get("/api/v1/pool")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Aroha Smith"))
                .andExpect(jsonPath("$.items[0].email").value("aroha@example.co.nz"))
                .andExpect(jsonPath("$.items[0].companyName").value("Kauri Ltd"))
                .andExpect(jsonPath("$.items[0].message").value("Need a deck"))
                .andExpect(jsonPath("$.items[0].source.name").value("Our website"))
                .andExpect(jsonPath("$.items[0].sourceDetail").value("/contact"))
                .andExpect(jsonPath("$.items[0].enquiryType.name").value("Repair"))
                .andExpect(jsonPath("$.items[0].privacyNoticeStatus").value("NOT_REQUIRED"))
                .andExpect(jsonPath("$.items[0].status").value("OPEN"));
        mockMvc.perform(rep.as(get("/api/v1/pool/summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openCount").value(1));
    }

    @Test
    void aPlatformEnquiryNeedsThePrivacyNoticeAndAnUnknownTypeIsIgnored() throws Exception {
        UUID tenant = testData.createTenant("Pool Platform Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Source platform = createSource(newAdmin(tenant), "Builderscrack", "PLATFORM", false);

        send(platform.key(), "{\"name\":\"Mere\",\"phone\":\"021 555 9999\",\"type\":\"Space travel\"}")
                .andExpect(status().isAccepted());

        mockMvc.perform(rep.as(get("/api/v1/pool")))
                .andExpect(jsonPath("$.items[0].privacyNoticeStatus").value("PENDING"))
                .andExpect(jsonPath("$.items[0].enquiryType").doesNotExist());
    }

    @Test
    void aPlainHtmlFormCanPostToTheAddress() throws Exception {
        UUID tenant = testData.createTenant("Pool Form Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Source website = createSource(newAdmin(tenant), "Form site", "WEBSITE", false);

        mockMvc.perform(post("/api/v1/public/enquiries/" + website.key())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        // A browser declares the length of the form it sends
                        .content("name=Hemi&email=hemi%40example.co.nz&message=Hello")
                        .with(request -> {
                            request.setRemoteAddr(nextAddress());
                            return request;
                        }))
                .andExpect(status().isAccepted());

        mockMvc.perform(rep.as(get("/api/v1/pool")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Hemi"));
    }

    @Test
    void theHoneypotIsAcceptedAndThrownAway() throws Exception {
        UUID tenant = testData.createTenant("Pool Honeypot Ltd");
        Source website = createSource(newAdmin(tenant), "Honeypot site", "WEBSITE", false);

        send(website.key(), "{\"name\":\"Robot\",\"email\":\"bot@example.com\",\"website\":\"http://spam.example\"}")
                .andExpect(status().isAccepted());
        // Also when the other fields are wrong, so a robot cannot tell
        send(website.key(), "{\"website\":\"x\"}").andExpect(status().isAccepted());

        assertThat(poolRows(tenant)).isZero();
    }

    @Test
    void enquiriesWithoutANameOrContactOrWithABadEmailAreRefused() throws Exception {
        UUID tenant = testData.createTenant("Pool Validation Ltd");
        Source website = createSource(newAdmin(tenant), "Validation site", "WEBSITE", false);

        send(website.key(), "{\"email\":\"a@example.com\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(website.key(), "{\"name\":\"No contact\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(website.key(), "{\"name\":\"Bad\",\"email\":\"not an email\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(website.key(), "{\"name\":\"Long\",\"phone\":\"021\",\"message\":\"" + "x".repeat(5001) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        assertThat(poolRows(tenant)).isZero();
    }

    @Test
    void aBodyOverTwentyKilobytesIsRefusedBeforeItIsRead() throws Exception {
        UUID tenant = testData.createTenant("Pool Big Body Ltd");
        Source website = createSource(newAdmin(tenant), "Big body site", "WEBSITE", false);

        send(website.key(), "{\"name\":\"Big\",\"phone\":\"021\",\"extra\":\"" + "x".repeat(21 * 1024) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(poolRows(tenant)).isZero();
    }

    @Test
    void aWrongKeyAHiddenSourceAndAReplacedKeyAreAllNotFound() throws Exception {
        UUID tenant = testData.createTenant("Pool Keys Ltd");
        Session admin = newAdmin(tenant);
        Source website = createSource(admin, "Key site", "WEBSITE", false);
        String body = "{\"name\":\"Hemi\",\"phone\":\"021 555 1111\"}";

        send("not-a-key", body)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        // A new key stops the old address at once
        String replaced = mockMvc.perform(
                        admin.json(post("/api/v1/lead-sources/" + website.id() + "/intake-key"), "{\"version\":0}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        send(website.key(), body).andExpect(status().isNotFound());
        String newKey = JsonPath.read(replaced, "$.intakeKey");
        send(newKey, body).andExpect(status().isAccepted());

        // A hidden source takes nothing
        mockMvc.perform(admin.json(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                                "/api/v1/lead-sources/" + website.id()),
                        "{\"name\":\"Key site\",\"thirdParty\":false,\"active\":false,\"version\":1}"))
                .andExpect(status().isOk());
        send(newKey, body).andExpect(status().isNotFound());
        assertThat(poolRows(tenant)).isEqualTo(1);
    }

    @Test
    void theIntakeIsRateLimitedPerAddressAndSourceAndPerSource() throws Exception {
        UUID tenant = testData.createTenant("Pool Limits Ltd");
        Source website = createSource(newAdmin(tenant), "Limits site", "WEBSITE", false);
        String body = "{\"name\":\"Hemi\",\"phone\":\"021 555 1111\"}";

        String oneAddress = nextAddress();
        for (int i = 0; i < 30; i++) {
            sendFrom(website.key(), body, oneAddress).andExpect(status().isAccepted());
        }
        sendFrom(website.key(), body, oneAddress)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));

        // 30 already went in; 30 more from other addresses fill the 60 a minute of the source.
        // The refused one did not count against the source.
        for (int i = 0; i < 30; i++) {
            send(website.key(), body).andExpect(status().isAccepted());
        }
        send(website.key(), body).andExpect(status().isTooManyRequests());
        assertThat(poolRows(tenant)).isEqualTo(60);
    }

    @Test
    void wrongKeysAreLimitedPerAddressAndNeverBlockARealForm() throws Exception {
        UUID tenant = testData.createTenant("Pool Wrong Keys Ltd");
        Source website = createSource(newAdmin(tenant), "Wrong keys site", "WEBSITE", false);
        String body = "{\"name\":\"Hemi\",\"phone\":\"021 555 1111\"}";

        String attacker = nextAddress();
        for (int i = 0; i < 20; i++) {
            sendFrom("wrong-" + i, body, attacker).andExpect(status().isNotFound());
        }
        sendFrom("wrong-next", body, attacker).andExpect(status().isTooManyRequests());
        // The same address still reaches a real key, and others are not affected
        sendFrom(website.key(), body, attacker).andExpect(status().isAccepted());
        send("wrong-elsewhere", body).andExpect(status().isNotFound());
    }

    @Test
    void aRobotWithLongFieldsIsAcceptedLikeAnyOtherAndThrownAway() throws Exception {
        UUID tenant = testData.createTenant("Pool Robot Ltd");
        Source website = createSource(newAdmin(tenant), "Robot site", "WEBSITE", false);

        send(website.key(), "{\"name\":\"" + "x".repeat(400) + "\",\"website\":\"" + "y".repeat(900) + "\"}")
                .andExpect(status().isAccepted());
        assertThat(poolRows(tenant)).isZero();
    }

    @Test
    void anyWebsiteMayPostButNoCredentialsAreAllowed() throws Exception {
        UUID tenant = testData.createTenant("Pool Cors Ltd");
        Source website = createSource(newAdmin(tenant), "Cors site", "WEBSITE", false);

        mockMvc.perform(options("/api/v1/public/enquiries/" + website.key())
                        .header("Origin", "https://www.example-builder.co.nz")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "*"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
        // Other paths stay closed to other origins
        mockMvc.perform(options("/api/v1/pool")
                        .header("Origin", "https://www.example-builder.co.nz")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void theListSearchesFiltersAndPages() throws Exception {
        UUID tenant = testData.createTenant("Pool List Ltd");
        Session admin = newAdmin(tenant);
        Source website = createSource(admin, "List site", "WEBSITE", false);
        Source platform = createSource(admin, "List platform", "PLATFORM", false);
        send(website.key(), "{\"name\":\"Aroha\",\"phone\":\"021 555 1234\",\"message\":\"Fence\"}");
        send(website.key(), "{\"name\":\"Ben\",\"email\":\"ben@example.com\",\"company\":\"Jones Ltd\"}");
        send(platform.key(), "{\"name\":\"Cara\",\"phone\":\"09 555 0000\",\"type\":\"Repair\"}");

        mockMvc.perform(admin.as(get("/api/v1/pool?pageSize=2")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Cara"));
        mockMvc.perform(admin.as(get("/api/v1/pool?q=jones")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Ben"));
        mockMvc.perform(admin.as(get("/api/v1/pool?q=5551234")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Aroha"));
        mockMvc.perform(admin.as(get("/api/v1/pool?sourceId=" + platform.id())))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Cara"));
        mockMvc.perform(admin.as(get("/api/v1/pool?pageSize=101"))).andExpect(status().isBadRequest());
    }

    @Test
    void onlyRolesWithTheSwitchSeeThePool() throws Exception {
        UUID tenant = testData.createTenant("Pool Switch Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Source website = createSource(newAdmin(tenant), "Switch site", "WEBSITE", false);
        send(website.key(), "{\"name\":\"Hemi\",\"phone\":\"021 555 1111\"}");
        String id = firstEnquiryId(rep);
        jdbcClient
                .sql("update roles set can_use_pool = false where tenant_id = ? and name = 'Sales rep'")
                .param(tenant)
                .update();

        mockMvc.perform(rep.as(get("/api/v1/pool"))).andExpect(status().isForbidden());
        mockMvc.perform(rep.as(get("/api/v1/pool/summary"))).andExpect(status().isForbidden());
        mockMvc.perform(rep.as(get("/api/v1/pool/" + id))).andExpect(status().isForbidden());
        mockMvc.perform(rep.json(post("/api/v1/pool/" + id + "/discard"), "{\"version\":0}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aDiscardedEnquiryLeavesThePoolForGoodAndGoesToTheAuditLog() throws Exception {
        UUID tenant = testData.createTenant("Pool Discard Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Source website = createSource(newAdmin(tenant), "Discard site", "WEBSITE", false);
        send(website.key(), "{\"name\":\"Spammer\",\"email\":\"spam@example.com\"}");
        String id = firstEnquiryId(rep);

        mockMvc.perform(rep.json(post("/api/v1/pool/" + id + "/discard"), "{\"version\":5}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        mockMvc.perform(rep.json(post("/api/v1/pool/" + id + "/discard"), "{\"version\":0}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(rep.json(post("/api/v1/pool/" + id + "/discard"), "{\"version\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        mockMvc.perform(rep.as(get("/api/v1/pool")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(rep.as(get("/api/v1/pool/" + id)))
                .andExpect(jsonPath("$.status").value("DISCARDED"));
        assertThat(jdbcClient
                        .sql("select count(*) from audit_logs where tenant_id = ? and action = 'DELETE'"
                                + " and entity_type = 'pool_enquiries' and entity_id = ? and user_id = ?")
                        .params(tenant, UUID.fromString(id), rep.userId())
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void aLeadCreatedFromAnEnquiryTakesItAndASecondLeadFails() throws Exception {
        UUID tenant = testData.createTenant("Pool Take Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Source website = createSource(newAdmin(tenant), "Take site", "WEBSITE", false);
        send(website.key(), "{\"name\":\"Aroha Smith\",\"email\":\"aroha@example.co.nz\",\"message\":\"Deck\"}");
        String id = firstEnquiryId(rep);

        String lead = createLead(rep, website, "Deck", id)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String leadId = JsonPath.read(lead, "$.id");

        mockMvc.perform(rep.as(get("/api/v1/pool")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(rep.as(get("/api/v1/pool/" + id)))
                .andExpect(jsonPath("$.status").value("TAKEN"));
        assertThat(jdbcClient
                        .sql("select lead_id from pool_enquiries where tenant_id = ? and id = ?")
                        .params(tenant, UUID.fromString(id))
                        .query(UUID.class)
                        .single())
                .isEqualTo(UUID.fromString(leadId));

        // A colleague who opened the same enquiry before is too late: no second lead is saved
        createLead(colleague, website, "Deck again", id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(jdbcClient
                        .sql("select count(*) from leads where tenant_id = ?")
                        .param(tenant)
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void aLeadFromAnEnquiryKeepsItsSourceAndNeedsTheSwitch() throws Exception {
        UUID tenant = testData.createTenant("Pool Take Rules Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Source website = createSource(newAdmin(tenant), "Rules site", "WEBSITE", false);
        Source other = createSource(newAdmin(tenant), "Other site", "WEBSITE", false);
        send(website.key(), "{\"name\":\"Aroha Smith\",\"email\":\"aroha@example.co.nz\"}");
        String id = firstEnquiryId(rep);

        createLead(rep, other, "Wrong source", id)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        jdbcClient
                .sql("update roles set can_use_pool = false where tenant_id = ? and name = 'Sales rep'")
                .param(tenant)
                .update();
        createLead(rep, website, "No switch", id)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // Nothing was saved by the two failed tries: no lead, no customer, the enquiry still open
        assertThat(count("leads", tenant)).isZero();
        assertThat(count("customers", tenant)).isZero();
        assertThat(jdbcClient
                        .sql("select status from pool_enquiries where tenant_id = ? and id = ?")
                        .params(tenant, UUID.fromString(id))
                        .query(String.class)
                        .single())
                .isEqualTo("OPEN");
    }

    @Test
    void aSourceWithPoolEnquiriesCanOnlyBeHidden() throws Exception {
        UUID tenant = testData.createTenant("Pool In Use Ltd");
        Session admin = newAdmin(tenant);
        Source website = createSource(admin, "In use site", "WEBSITE", false);
        send(website.key(), "{\"name\":\"Hemi\",\"phone\":\"021 555 1111\"}");

        mockMvc.perform(admin.as(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                        "/api/v1/lead-sources/" + website.id())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
        String sources = mockMvc.perform(admin.as(get("/api/v1/lead-sources?pageSize=100")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Integer> counts = JsonPath.read(sources, "$.items[?(@.id=='" + website.id() + "')].recordCount");
        assertThat(counts).containsExactly(1);
    }

    @Test
    void tenantsNeverSeeEachOthersEnquiries() throws Exception {
        UUID tenantA = testData.createTenant("Pool Tenant A Ltd");
        UUID tenantB = testData.createTenant("Pool Tenant B Ltd");
        Session adminA = newAdmin(tenantA);
        Session adminB = newAdmin(tenantB);
        Source websiteA = createSource(adminA, "A site", "WEBSITE", false);
        Source websiteB = createSource(adminB, "B site", "WEBSITE", false);
        send(websiteA.key(), "{\"name\":\"Only A\",\"phone\":\"021 555 1111\"}");
        send(websiteB.key(), "{\"name\":\"Only B\",\"phone\":\"021 555 2222\"}");
        String idOfA = firstEnquiryId(adminA);

        mockMvc.perform(adminB.as(get("/api/v1/pool")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Only B"));
        mockMvc.perform(adminB.as(get("/api/v1/pool/" + idOfA))).andExpect(status().isNotFound());
        mockMvc.perform(adminB.json(post("/api/v1/pool/" + idOfA + "/discard"), "{\"version\":0}"))
                .andExpect(status().isNotFound());
        // B cannot take A's enquiry into a lead either
        createLead(adminB, websiteB, "Stolen", idOfA).andExpect(status().isNotFound());
        assertThat(count("leads", tenantB)).isZero();
        assertThat(poolRows(tenantA)).isEqualTo(1);
        assertThat(poolRows(tenantB)).isEqualTo(1);
    }

    private record Source(String id, String key) {}

    /** An admin of the tenant; settings and pool are open to admins. */
    private Session newAdmin(UUID tenant) throws Exception {
        return testSessions.signInNewMember(tenant, "Admin");
    }

    private Source createSource(Session admin, String name, String kind, boolean thirdParty) throws Exception {
        String body = mockMvc.perform(admin.json(
                        post("/api/v1/lead-sources"),
                        "{\"name\":\"" + name + "\",\"kind\":\"" + kind + "\",\"thirdParty\":" + thirdParty + "}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return new Source(JsonPath.read(body, "$.id"), JsonPath.read(body, "$.intakeKey"));
    }

    private ResultActions send(String key, String json) throws Exception {
        return sendFrom(key, json, nextAddress());
    }

    private ResultActions sendFrom(String key, String json, String address) throws Exception {
        return mockMvc.perform(post("/api/v1/public/enquiries/" + key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                }));
    }

    private static String nextAddress() {
        int n = NEXT_ADDRESS.incrementAndGet();
        return "10.9." + (n / 250) + "." + (n % 250 + 1);
    }

    private String firstEnquiryId(Session session) throws Exception {
        String body = mockMvc.perform(session.as(get("/api/v1/pool")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.items[0].id");
    }

    private ResultActions createLead(Session session, Source source, String name, String enquiryId) throws Exception {
        String types = mockMvc.perform(session.as(get("/api/v1/enquiry-types?pageSize=100")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> typeIds = JsonPath.read(types, "$.items[?(@.name == 'Repair')].id");
        return mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\"" + typeIds.get(0) + "\",\"sourceId\":\""
                        + source.id() + "\",\"ownerId\":\"" + session.userId() + "\","
                        + "\"person\":{\"name\":\"Aroha Smith\",\"email\":\"aroha@example.co.nz\"},"
                        + "\"poolEnquiryId\":\"" + enquiryId + "\"}"));
    }

    private long poolRows(UUID tenant) {
        return count("pool_enquiries", tenant);
    }

    private long count(String table, UUID tenant) {
        return jdbcClient
                .sql("select count(*) from " + table + " where tenant_id = ?")
                .param(tenant)
                .query(Long.class)
                .single();
    }
}
