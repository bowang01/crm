package nz.co.fernwork.crm.compliance.privacyrequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class PrivacyRequestApiTests {

    private static final String EMAIL = "aroha@example.co.nz";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Value("${crm.files.root}")
    String filesRoot;

    /** The records of one person, built through the API. */
    private record Person(
            String customerId,
            String leadId,
            String deletedLeadId,
            String projectId,
            String quoteId,
            String photoId,
            String pdfId) {}

    @Test
    void onlyAdminsMayUsePrivacyRequestsEvenWithTheManageSettingsSwitch() throws Exception {
        UUID tenant = testData.createTenant("Privacy Roles Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session manager = testSessions.signInNewMember(tenant, "Manager");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(admin, "Aroha Smith", EMAIL);
        String requestId = createRequest(admin, "ACCESS", customerId);

        for (Session member : List.of(manager, rep)) {
            assertForbidden(member, customerId, requestId);
        }
        jdbcClient
                .sql("update roles set can_manage_settings = true where tenant_id = ?")
                .param(tenant)
                .update();
        assertForbidden(manager, customerId, requestId);

        // Nothing happened
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].status").value("OPEN"));
        assertThat(count("select count(*) from customers where tenant_id = ? and deleted_at is null", tenant))
                .isEqualTo(1);
    }

    @Test
    void aRequestIsLoggedWithADeadlineOfTwentyWorkingDaysAndListedNewestFirst() throws Exception {
        UUID tenant = testData.createTenant("Privacy Create Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Aroha Smith", EMAIL);

        String body = mockMvc.perform(admin.json(
                        post("/api/v1/privacy-requests"),
                        "{\"type\":\"CORRECTION\",\"customerId\":\"" + customerId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CORRECTION"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.customerId").value(customerId))
                .andExpect(jsonPath("$.personName").value("Aroha Smith"))
                .andExpect(jsonPath("$.completedAt").doesNotExist())
                .andExpect(jsonPath("$.version").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        Instant received = Instant.parse(JsonPath.read(body, "$.receivedAt"));
        Instant due = Instant.parse(JsonPath.read(body, "$.dueAt"));
        assertThat(due).isEqualTo(dueAfterTwentyWorkingDays(received));

        String second = createRequest(admin, "ACCESS", customerId);
        String third = createRequest(admin, "PURGE", customerId);
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].id").value(third))
                .andExpect(jsonPath("$.items[1].id").value(second));
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests?page=2&pageSize=2")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1));
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests?page=0"))).andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests?pageSize=101"))).andExpect(status().isBadRequest());
        assertThat(count("select count(*) from privacy_requests where tenant_id = ?", tenant))
                .isEqualTo(3);
    }

    @Test
    void invalidRequestsAreRefused() throws Exception {
        UUID tenant = testData.createTenant("Privacy Invalid Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Aroha Smith", EMAIL);
        String requestId = createRequest(admin, "CORRECTION", customerId);

        mockMvc.perform(admin.json(post("/api/v1/privacy-requests"), "{\"customerId\":\"" + customerId + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(admin.json(
                        post("/api/v1/privacy-requests"), "{\"type\":\"SELL\",\"customerId\":\"" + customerId + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests"), "{\"type\":\"ACCESS\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(
                        post("/api/v1/privacy-requests"),
                        "{\"type\":\"ACCESS\",\"customerId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        // Correction input
        for (String bad : List.of(
                "{\"name\":\" \"}",
                "{}",
                "{\"name\":\"" + "n".repeat(201) + "\"}",
                "{\"name\":\"A\",\"email\":\"not-an-email\"}",
                "{\"name\":\"A\",\"phone\":\"call me\"}",
                "{\"name\":\"A\",\"postcode\":\"12\"}")) {
            mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + requestId + "/correction"), bad))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        // Purge must be confirmed; a decline needs a note
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + requestId + "/purge"), "{\"confirmed\":false}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + requestId + "/purge"), "{}"))
                .andExpect(status().isBadRequest());
        for (String bad : List.of("{\"note\":\" \"}", "{}", "{\"note\":\"" + "n".repeat(1001) + "\"}")) {
            mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + requestId + "/decline"), bad))
                    .andExpect(status().isBadRequest());
        }
        // Unknown request
        UUID unknown = UUID.randomUUID();
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/" + unknown + "/export")))
                .andExpect(status().isNotFound());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + unknown + "/correction"), "{\"name\":\"A\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + unknown + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + unknown + "/decline"), "{\"note\":\"x\"}"))
                .andExpect(status().isNotFound());
        // Nothing changed
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].status").value("OPEN"));
        assertThat(count("select count(*) from audit_logs where tenant_id = ? and entity_type = 'customers'", tenant))
                .isZero();
    }

    @Test
    void peopleAreFoundByNameEmailOrPhoneAlsoWhenDeleted() throws Exception {
        UUID tenant = testData.createTenant("Privacy Search Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        customer(admin, "Aroha Smith", EMAIL);
        String hemi = customer(admin, "Hemi Ngata", "hemi@example.co.nz");
        mockMvc.perform(admin.as(delete("/api/v1/customers/" + hemi))).andExpect(status().isNoContent());

        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/people?search=aroha")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Aroha Smith"))
                .andExpect(jsonPath("$.items[0].email").value(EMAIL))
                .andExpect(jsonPath("$.items[0].deleted").value(false));
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/people?search=021 555")))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/people?search=hemi@EXAMPLE")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(hemi))
                .andExpect(jsonPath("$.items[0].deleted").value(true));
        // A wildcard is text, not a pattern
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/people?search=%25%25")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/people?search=a")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/people?search=" + "a".repeat(101))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/people"))).andExpect(status().isBadRequest());
    }

    @Test
    void anExportHoldsTheDataAndTheFilesOfThePersonAndCanBeSentAgain() throws Exception {
        UUID tenant = testData.createTenant("Privacy Export Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        Person person = populate(admin, colleague, "Aroha Smith", EMAIL);
        String other = customer(admin, "Mere Walker", "mere@example.co.nz");
        meeting(admin, other, "Joint site visit", "[\"AROHA@example.co.nz\",\"mere@example.co.nz\"]");
        String requestId = createRequest(admin, "ACCESS", person.customerId());

        byte[] zip = mockMvc.perform(admin.as(get("/api/v1/privacy-requests/" + requestId + "/export")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/zip"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment;")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        Map<String, byte[]> entries = unzip(zip);
        assertThat(entries.keySet())
                .containsExactlyInAnyOrder(
                        "data.json",
                        "files/" + person.photoId() + "-front.png",
                        "files/" + person.pdfId() + "-quote.pdf");
        assertThat(entries.get("files/" + person.pdfId() + "-quote.pdf")).isEqualTo(pdfBytes());
        assertThat(ImageIO.read(new ByteArrayInputStream(entries.get("files/" + person.photoId() + "-front.png")))
                        .getWidth())
                .isEqualTo(1600);
        String json = new String(entries.get("data.json"), java.nio.charset.StandardCharsets.UTF_8);
        assertThat((String) JsonPath.read(json, "$.customers[0].name")).isEqualTo("Aroha Smith");
        assertThat((String) JsonPath.read(json, "$.customers[0].email")).isEqualTo(EMAIL);
        assertThat((List<?>) JsonPath.read(json, "$.leads")).hasSize(2);
        assertThat((List<?>) JsonPath.read(json, "$.leadStageHistory")).isNotEmpty();
        assertThat((List<?>) JsonPath.read(json, "$.projects")).hasSize(1);
        assertThat((List<?>) JsonPath.read(json, "$.quotes")).hasSize(1);
        assertThat((List<?>) JsonPath.read(json, "$.quoteLines")).hasSize(1);
        assertThat((List<?>) JsonPath.read(json, "$.activities")).hasSize(1);
        assertThat((List<?>) JsonPath.read(json, "$.tasks")).hasSize(1);
        assertThat((List<?>) JsonPath.read(json, "$.meetings")).hasSize(1);
        assertThat((List<?>) JsonPath.read(json, "$.files")).hasSize(2);
        // A meeting of another customer shows only that the person was invited
        assertThat((List<?>) JsonPath.read(json, "$.meetingsInvitedTo")).hasSize(1);
        assertThat((String) JsonPath.read(json, "$.meetingsInvitedTo[0].title")).isEqualTo("Joint site visit");
        assertThat((Object) JsonPath.read(json, "$.meetingsInvitedTo[0]")).isInstanceOf(Map.class);
        assertThat(json).doesNotContain("tenant_id", "storage_key", "thumbnail_key", "mere@example.co.nz", "Mere");

        // The first export completes the request; it can still be sent again
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests")))
                .andExpect(jsonPath("$.items[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.items[0].outcomeNote").value("Data exported"))
                .andExpect(jsonPath("$.items[0].completedAt").exists());
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/" + requestId + "/export")))
                .andExpect(status().isOk());
        assertThat(count(
                        "select count(*) from audit_logs where tenant_id = ? and action = 'EXPORT'"
                                + " and entity_type = 'customers' and entity_id = '" + person.customerId() + "'",
                        tenant))
                .isEqualTo(2);
        // The export changed nothing
        assertThat(count("select count(*) from customers where tenant_id = ?", tenant))
                .isEqualTo(2);
    }

    @Test
    void aCorrectionReplacesTheDetailsOnTheCustomerAllItsLeadsAndTheInvitedPeopleOfMeetings() throws Exception {
        UUID tenant = testData.createTenant("Privacy Correct Ltd");
        UUID otherTenant = testData.createTenant("Privacy Correct Other Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(otherTenant, "Admin");
        Person person = populate(admin, colleague, "Aroha Smith", EMAIL);
        String other = customer(admin, "Mere Walker", "mere@example.co.nz");
        String otherMeeting = meeting(admin, other, "Joint visit", "[\"AROHA@example.co.nz\",\"mere@example.co.nz\"]");
        String ownMeeting = jdbcClient
                .sql("select id from meetings where tenant_id = ? and customer_id = ?")
                .params(tenant, UUID.fromString(person.customerId()))
                .query(UUID.class)
                .single()
                .toString();
        String strangerCustomer = customer(stranger, "Aroha Smith", EMAIL);
        String strangerMeeting = meeting(stranger, strangerCustomer, "Their visit", "[\"" + EMAIL + "\"]");
        String takenBy = customer(admin, "Taken Email", "taken@example.co.nz");
        String requestId = createRequest(admin, "CORRECTION", person.customerId());

        // Another live customer already has the email: nothing changes
        mockMvc.perform(admin.json(
                        post("/api/v1/privacy-requests/" + requestId + "/correction"),
                        "{\"name\":\"Aroha Jones\",\"email\":\"TAKEN@example.co.nz\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
        assertThat(text("select name from customers where id = ?", person.customerId()))
                .isEqualTo("Aroha Smith");
        assertThat(attendees(ownMeeting)).contains(EMAIL);
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests")))
                .andExpect(jsonPath("$.items[0].status").value("OPEN"));

        mockMvc.perform(admin.json(
                        post("/api/v1/privacy-requests/" + requestId + "/correction"),
                        "{\"name\":\" Aroha Jones \",\"jobTitle\":\"Director\",\"phone\":\"09 555 0000\","
                                + "\"email\":\"aroha.jones@example.co.nz\",\"addressLine1\":\"1 Queen St\","
                                + "\"city\":\"Auckland\",\"postcode\":\"1010\",\"remark\":\"Prefers email\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.personName").value("Aroha Jones"))
                .andExpect(jsonPath("$.outcomeNote").value("Details corrected"));

        // The customer: the company was left out, so it is cleared
        Map<String, Object> customer = jdbcClient
                .sql("select name, company_name, job_title, phone, email, version from customers where id = ?")
                .param(UUID.fromString(person.customerId()))
                .query()
                .singleRow();
        assertThat(customer)
                .containsEntry("name", "Aroha Jones")
                .containsEntry("company_name", null)
                .containsEntry("job_title", "Director")
                .containsEntry("phone", "09 555 0000")
                .containsEntry("email", "aroha.jones@example.co.nz");
        assertThat(((Number) customer.get("version")).intValue()).isPositive();
        // Both leads, the deleted one too, carry the new copy of the person
        List<Map<String, Object>> leads = jdbcClient
                .sql("select person_name, company_name, job_title, phone, email from leads"
                        + " where tenant_id = ? and customer_id = ?")
                .params(tenant, UUID.fromString(person.customerId()))
                .query()
                .listOfRows();
        assertThat(leads).hasSize(2);
        assertThat(leads)
                .allSatisfy(lead -> assertThat(lead)
                        .containsEntry("person_name", "Aroha Jones")
                        .containsEntry("company_name", null)
                        .containsEntry("job_title", "Director")
                        .containsEntry("phone", "09 555 0000")
                        .containsEntry("email", "aroha.jones@example.co.nz"));
        // The invited people: also in a meeting of another customer; the other tenant keeps its own
        assertThat(attendees(ownMeeting)).containsExactly("aroha.jones@example.co.nz", "bob@example.com");
        assertThat(attendees(otherMeeting)).containsExactly("aroha.jones@example.co.nz", "mere@example.co.nz");
        assertThat(attendees(strangerMeeting)).containsExactly(EMAIL);
        assertThat(text("select name from customers where id = ?", strangerCustomer))
                .isEqualTo("Aroha Smith");
        assertThat(text("select name from customers where id = ?", takenBy)).isEqualTo("Taken Email");
        assertThat(text("select name from customers where id = ?", other)).isEqualTo("Mere Walker");

        // The audit entry names the fields, never the values
        String details = text(
                "select details::text from audit_logs where action = 'CORRECTION' and entity_id = ?",
                person.customerId());
        List<String> fields = JsonPath.read(details, "$.fields");
        assertThat(fields).containsExactlyInAnyOrder("name", "company_name", "job_title", "phone", "email");
        assertThat(details).doesNotContain("Jones", "Aroha", "555");
        assertThat(count("select count(*) from audit_logs where tenant_id = ? and action = 'CORRECTION'", tenant))
                .isEqualTo(1);
        // Answered once only
        mockMvc.perform(admin.json(
                        post("/api/v1/privacy-requests/" + requestId + "/correction"), "{\"name\":\"Aroha Again\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void aCorrectionWithNoEmailRemovesTheOldEmailFromInvitedPeople() throws Exception {
        UUID tenant = testData.createTenant("Privacy Clear Email Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Aroha Smith", EMAIL);
        String meetingId = meeting(admin, customerId, "Visit", "[\"" + EMAIL + "\",\"bob@example.com\"]");
        String requestId = createRequest(admin, "CORRECTION", customerId);

        mockMvc.perform(admin.json(
                        post("/api/v1/privacy-requests/" + requestId + "/correction"), "{\"name\":\"Aroha Smith\"}"))
                .andExpect(status().isOk());

        assertThat(jdbcClient
                        .sql("select email is null from customers where id = ?")
                        .param(UUID.fromString(customerId))
                        .query(Boolean.class)
                        .single())
                .isTrue();
        assertThat(attendees(meetingId)).containsExactly("bob@example.com");
    }

    @Test
    void aRequestOfTheWrongKindOrAlreadyAnsweredIsRefusedAndADeclineKeepsTheData() throws Exception {
        UUID tenant = testData.createTenant("Privacy State Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Aroha Smith", EMAIL);
        String access = createRequest(admin, "ACCESS", customerId);
        String correction = createRequest(admin, "CORRECTION", customerId);
        String purge = createRequest(admin, "PURGE", customerId);

        // Wrong kind
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/" + correction + "/export")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/" + purge + "/export")))
                .andExpect(status().isConflict());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + access + "/correction"), "{\"name\":\"A\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + purge + "/correction"), "{\"name\":\"A\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + access + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isConflict());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + correction + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isConflict());
        assertThat(count("select count(*) from customers where tenant_id = ? and deleted_at is null", tenant))
                .isEqualTo(1);
        assertThat(count("select count(*) from audit_logs where tenant_id = ? and entity_type = 'customers'", tenant))
                .isZero();

        // A decline closes the request; the data stays and nothing more can be done with it
        mockMvc.perform(admin.json(
                        post("/api/v1/privacy-requests/" + purge + "/decline"),
                        "{\"note\":\"  Identity not confirmed  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.outcomeNote").value("Identity not confirmed"))
                .andExpect(jsonPath("$.completedAt").exists());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + purge + "/decline"), "{\"note\":\"again\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + purge + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isConflict());
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + access + "/decline"), "{\"note\":\"No\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/" + access + "/export")))
                .andExpect(status().isConflict());
        assertThat(count("select count(*) from customers where tenant_id = ? and deleted_at is null", tenant))
                .isEqualTo(1);
    }

    @Test
    void aPurgeDeletesEverythingAboutThePersonForGoodAndLeavesOthersAlone() throws Exception {
        UUID tenant = testData.createTenant("Privacy Purge Ltd");
        UUID otherTenant = testData.createTenant("Privacy Purge Other Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(otherTenant, "Admin");
        Session strangerColleague = testSessions.signInNewMember(otherTenant, "Admin");
        Person person = populate(admin, colleague, "Aroha Smith", EMAIL);
        Person neighbour = populate(admin, colleague, "Mere Walker", "mere@example.co.nz");
        String sharedMeeting = meeting(
                admin, neighbour.customerId(), "Joint visit", "[\"AROHA@example.co.nz\",\"mere@example.co.nz\"]");
        Person elsewhere = populate(stranger, strangerColleague, "Aroha Smith", EMAIL);
        String elsewhereMeeting = meeting(stranger, elsewhere.customerId(), "Their visit", "[\"" + EMAIL + "\"]");
        UUID customer = UUID.fromString(person.customerId());
        UUID leadA = UUID.fromString(person.leadId());
        UUID leadB = UUID.fromString(person.deletedLeadId());
        UUID quote = UUID.fromString(person.quoteId());
        List<String> keys = jdbcClient
                .sql("select storage_key from attachments where customer_id = ? union all"
                        + " select thumbnail_key from attachments where customer_id = ? and thumbnail_key is not null")
                .params(customer, customer)
                .query(String.class)
                .list();
        assertThat(keys).hasSize(3);
        assertThat(keys)
                .allSatisfy(
                        key -> assertThat(Files.exists(Path.of(filesRoot, key))).isTrue());
        List<String> neighbourKeys = jdbcClient
                .sql("select storage_key from attachments where customer_id = ?")
                .param(UUID.fromString(neighbour.customerId()))
                .query(String.class)
                .list();
        List<String> elsewhereKeys = jdbcClient
                .sql("select storage_key from attachments where customer_id = ?")
                .param(UUID.fromString(elsewhere.customerId()))
                .query(String.class)
                .list();
        long rowsBefore = rowsAbout(tenant, customer, leadA, leadB, quote);
        assertThat(rowsBefore).isGreaterThan(10);
        assertThat(count(
                        "select count(*) from notifications where tenant_id = ? and entity_id = '" + customer + "'",
                        tenant))
                .isEqualTo(1);
        long neighbourRows = rowsAbout(
                tenant,
                UUID.fromString(neighbour.customerId()),
                UUID.fromString(neighbour.leadId()),
                UUID.fromString(neighbour.deletedLeadId()),
                UUID.fromString(neighbour.quoteId()));
        long elsewhereRows = rowsAbout(
                otherTenant,
                UUID.fromString(elsewhere.customerId()),
                UUID.fromString(elsewhere.leadId()),
                UUID.fromString(elsewhere.deletedLeadId()),
                UUID.fromString(elsewhere.quoteId()));
        long tenantNotifications = count("select count(*) from notifications where tenant_id = ?", tenant);
        String requestId = createRequest(admin, "PURGE", person.customerId());

        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + requestId + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.outcomeNote").value("Data deleted"))
                .andExpect(jsonPath("$.customerId").doesNotExist())
                .andExpect(jsonPath("$.personName").doesNotExist());

        // No row is left about the person, not even a soft-deleted one
        assertThat(rowsAbout(tenant, customer, leadA, leadB, quote)).isZero();
        assertThat(count(
                        "select count(*) from notifications where tenant_id = ? and entity_id in ('" + customer + "','"
                                + leadA + "','" + leadB + "','" + person.projectId() + "','" + quote + "')",
                        tenant))
                .isZero();
        assertThat(count("select count(*) from notifications where tenant_id = ?", tenant))
                .isEqualTo(tenantNotifications - 1);
        // The files and thumbnails are gone from the disk
        assertThat(keys)
                .allSatisfy(
                        key -> assertThat(Files.exists(Path.of(filesRoot, key))).isFalse());
        // The request stays, without the customer
        assertThat(jdbcClient
                        .sql("select status || ':' || (customer_id is null) from privacy_requests where id = ?")
                        .param(UUID.fromString(requestId))
                        .query(String.class)
                        .single())
                .isEqualTo("COMPLETED:true");
        assertThat(count(
                        "select count(*) from audit_logs where tenant_id = ? and action = 'PURGE'"
                                + " and entity_type = 'customers' and entity_id = '" + customer + "'",
                        tenant))
                .isEqualTo(1);
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests/people?search=Aroha")))
                .andExpect(jsonPath("$.total").value(0));
        // The email is out of the meeting of the neighbour, which stays
        assertThat(attendees(sharedMeeting)).containsExactly("mere@example.co.nz");
        // The neighbour and the other tenant are untouched
        assertThat(rowsAbout(
                        tenant,
                        UUID.fromString(neighbour.customerId()),
                        UUID.fromString(neighbour.leadId()),
                        UUID.fromString(neighbour.deletedLeadId()),
                        UUID.fromString(neighbour.quoteId())))
                .isEqualTo(neighbourRows);
        assertThat(rowsAbout(
                        otherTenant,
                        UUID.fromString(elsewhere.customerId()),
                        UUID.fromString(elsewhere.leadId()),
                        UUID.fromString(elsewhere.deletedLeadId()),
                        UUID.fromString(elsewhere.quoteId())))
                .isEqualTo(elsewhereRows);
        assertThat(attendees(elsewhereMeeting)).containsExactly(EMAIL);
        assertThat(neighbourKeys)
                .isNotEmpty()
                .allSatisfy(
                        key -> assertThat(Files.exists(Path.of(filesRoot, key))).isTrue());
        assertThat(elsewhereKeys)
                .isNotEmpty()
                .allSatisfy(
                        key -> assertThat(Files.exists(Path.of(filesRoot, key))).isTrue());
        // Cannot be done twice
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + requestId + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isConflict());
    }

    @Test
    void aDeletedCustomerCanBePurgedToo() throws Exception {
        UUID tenant = testData.createTenant("Privacy Deleted Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Hemi Ngata", "hemi@example.co.nz");
        String fileId = createdId(upload(admin, customerId, "plan.pdf", pdfBytes()));
        String key = text("select storage_key from attachments where id = ?", fileId);
        mockMvc.perform(admin.as(delete("/api/v1/customers/" + customerId))).andExpect(status().isNoContent());
        assertThat(count("select count(*) from customers where tenant_id = ? and deleted_at is not null", tenant))
                .isEqualTo(1);
        // The content stays on the disk after a delete
        assertThat(Files.exists(Path.of(filesRoot, key))).isTrue();

        String requestId = createRequest(admin, "PURGE", customerId);
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests")))
                .andExpect(jsonPath("$.items[0].personName").value("Hemi Ngata"));
        mockMvc.perform(admin.json(post("/api/v1/privacy-requests/" + requestId + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isOk());

        assertThat(count("select count(*) from customers where tenant_id = ?", tenant))
                .isZero();
        assertThat(count("select count(*) from attachments where tenant_id = ?", tenant))
                .isZero();
        assertThat(Files.exists(Path.of(filesRoot, key))).isFalse();
    }

    @Test
    void otherTenantsCannotFindExportCorrectOrPurgeAPersonOrSeeTheRequests() throws Exception {
        UUID tenant = testData.createTenant("Privacy Tenant A Ltd");
        UUID other = testData.createTenant("Privacy Tenant B Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        Person person = populate(admin, colleague, "Aroha Smith", EMAIL);
        String access = createRequest(admin, "ACCESS", person.customerId());
        String correction = createRequest(admin, "CORRECTION", person.customerId());
        String purge = createRequest(admin, "PURGE", person.customerId());
        String key = text("select storage_key from attachments where id = ?", person.pdfId());
        String strangerCustomer = customer(stranger, "Their Customer", "their@example.co.nz");
        String strangerRequest = createRequest(stranger, "ACCESS", strangerCustomer);

        mockMvc.perform(stranger.as(get("/api/v1/privacy-requests")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(strangerRequest));
        mockMvc.perform(stranger.as(get("/api/v1/privacy-requests/people?search=aroha")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        for (String type : List.of("ACCESS", "CORRECTION", "PURGE")) {
            mockMvc.perform(stranger.json(
                            post("/api/v1/privacy-requests"),
                            "{\"type\":\"" + type + "\",\"customerId\":\"" + person.customerId() + "\"}"))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(stranger.as(get("/api/v1/privacy-requests/" + access + "/export")))
                .andExpect(status().isNotFound());
        mockMvc.perform(stranger.json(
                        post("/api/v1/privacy-requests/" + correction + "/correction"), "{\"name\":\"X\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(stranger.json(post("/api/v1/privacy-requests/" + purge + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(stranger.json(post("/api/v1/privacy-requests/" + access + "/decline"), "{\"note\":\"x\"}"))
                .andExpect(status().isNotFound());

        // Everything of tenant A is still there and the requests are still open
        mockMvc.perform(admin.as(get("/api/v1/privacy-requests")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].status").value("OPEN"))
                .andExpect(jsonPath("$.items[1].status").value("OPEN"))
                .andExpect(jsonPath("$.items[2].status").value("OPEN"));
        assertThat(text("select name from customers where id = ?", person.customerId()))
                .isEqualTo("Aroha Smith");
        assertThat(count("select count(*) from leads where tenant_id = ?", tenant))
                .isEqualTo(2);
        assertThat(Files.exists(Path.of(filesRoot, key))).isTrue();
        assertThat(count("select count(*) from audit_logs where tenant_id = ? and entity_type = 'customers'", tenant))
                .isZero();
    }

    // ---- Setup and checks ----

    /** A customer with an open lead and a deleted one, a project, a quote, a note, a task, a meeting and files. */
    private Person populate(Session admin, Session colleague, String name, String email) throws Exception {
        String customerId = createdId(mockMvc.perform(admin.json(
                post("/api/v1/customers"),
                "{\"name\":\"" + name + "\",\"companyName\":\"Smith Builders\",\"jobTitle\":\"Owner\","
                        + "\"phone\":\"021 555 1234\",\"email\":\"" + email + "\",\"addressLine1\":\"1 Queen St\","
                        + "\"city\":\"Auckland\",\"postcode\":\"1010\",\"remark\":\"Prefers email\",\"sourceId\":\""
                        + idByName(admin, "/api/v1/lead-sources?pageSize=100", "Email") + "\",\"ownerId\":\""
                        + admin.userId() + "\"}")));
        String leadId = lead(admin, "Deck", customerId);
        String deletedLeadId = lead(admin, "Old shed", customerId);
        mockMvc.perform(admin.as(delete("/api/v1/leads/" + deletedLeadId))).andExpect(status().isNoContent());
        String projectId = createdId(mockMvc.perform(
                admin.json(post("/api/v1/projects"), "{\"customerId\":\"" + customerId + "\",\"name\":\"Fence\"}")));
        String quoteId = createdId(mockMvc.perform(admin.json(
                post("/api/v1/quotes"),
                "{\"leadId\":\"" + leadId + "\",\"validUntil\":\""
                        + LocalDate.now().plusDays(30)
                        + "\",\"title\":\"Deck\",\"lines\":[{\"description\":\"Boards\",\"quantity\":2,"
                        + "\"unitPrice\":100}]}")));
        // A note that tells a colleague, so a notification points at the customer
        mockMvc.perform(admin.json(
                        post("/api/v1/activities"),
                        "{\"customerId\":\"" + customerId + "\",\"type\":\"NOTE\",\"content\":\"Called back\","
                                + "\"mentionIds\":[\"" + colleague.userId() + "\"]}"))
                .andExpect(status().isCreated());
        mockMvc.perform(admin.json(
                        post("/api/v1/tasks"), "{\"customerId\":\"" + customerId + "\",\"title\":\"Send the quote\"}"))
                .andExpect(status().isCreated());
        meeting(admin, customerId, "Site visit", "[\"" + email + "\",\"bob@example.com\"]");
        String photoId = createdId(upload(admin, customerId, "front.png", png(1600, 800)));
        String pdfId = createdId(uploadToLead(admin, leadId, "quote.pdf", pdfBytes()));
        return new Person(customerId, leadId, deletedLeadId, projectId, quoteId, photoId, pdfId);
    }

    /** Rows about the person in every table that holds them, deleted ones included. */
    private long rowsAbout(UUID tenant, UUID customer, UUID leadA, UUID leadB, UUID quote) {
        long total = 0;
        total += one("select count(*) from customers where tenant_id = ? and id = ?", tenant, customer);
        for (String table : List.of("leads", "projects", "quotes", "activities", "tasks", "meetings", "attachments")) {
            total +=
                    one("select count(*) from " + table + " where tenant_id = ? and customer_id = ?", tenant, customer);
        }
        total += jdbcClient
                .sql("select count(*) from lead_stage_history where tenant_id = ? and lead_id in (?, ?)")
                .params(tenant, leadA, leadB)
                .query(Long.class)
                .single();
        total += one("select count(*) from quote_lines where tenant_id = ? and quote_id = ?", tenant, quote);
        return total;
    }

    private long one(String sql, UUID tenant, UUID id) {
        return jdbcClient.sql(sql).params(tenant, id).query(Long.class).single();
    }

    private void assertForbidden(Session member, String customerId, String requestId) throws Exception {
        String base = "/api/v1/privacy-requests";
        mockMvc.perform(member.as(get(base)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(member.as(get(base + "/people?search=Aroha"))).andExpect(status().isForbidden());
        mockMvc.perform(member.json(post(base), "{\"type\":\"ACCESS\",\"customerId\":\"" + customerId + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(member.as(get(base + "/" + requestId + "/export"))).andExpect(status().isForbidden());
        mockMvc.perform(member.json(post(base + "/" + requestId + "/correction"), "{\"name\":\"X\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(member.json(post(base + "/" + requestId + "/purge"), "{\"confirmed\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(member.json(post(base + "/" + requestId + "/decline"), "{\"note\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    /** Twenty working days (Monday to Friday) later, counted from the day received in Pacific/Auckland. */
    private static Instant dueAfterTwentyWorkingDays(Instant received) {
        ZoneId zone = ZoneId.of("Pacific/Auckland");
        LocalDate day = received.atZone(zone).toLocalDate();
        // A weekend counts as the Friday before; then 20 working days are exactly four weeks
        while (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY) {
            day = day.minusDays(1);
        }
        return day.plusDays(28 + 1).atStartOfDay(zone).toInstant();
    }

    private static Map<String, byte[]> unzip(byte[] zip) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                entries.put(entry.getName(), in.readAllBytes());
            }
        }
        return entries;
    }

    private static byte[] pdfBytes() {
        return "%PDF-1.7 the signed quote".getBytes();
    }

    private static byte[] png(int width, int height) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private ResultActions upload(Session session, String customerId, String name, byte[] content) throws Exception {
        return mockMvc.perform(session.as(multipart("/api/v1/attachments")
                .file(new MockMultipartFile("file", name, "application/octet-stream", content))
                .param("customerId", customerId)));
    }

    private ResultActions uploadToLead(Session session, String leadId, String name, byte[] content) throws Exception {
        return mockMvc.perform(session.as(multipart("/api/v1/attachments")
                .file(new MockMultipartFile("file", name, "application/octet-stream", content))
                .param("leadId", leadId)));
    }

    private String meeting(Session session, String customerId, String title, String attendees) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/meetings"),
                "{\"customerId\":\"" + customerId + "\",\"title\":\"" + title + "\",\"type\":\"SITE\",\"startsAt\":\""
                        + Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS)
                        + "\",\"durationMinutes\":30,\"attendees\":" + attendees + "}")));
    }

    /** The invited people of a meeting, in lower case, in their order. */
    private List<String> attendees(String meetingId) {
        String json = text("select attendees::text from meetings where id = ?", meetingId);
        List<String> emails = JsonPath.read(json, "$");
        return emails.stream().map(String::toLowerCase).toList();
    }

    private String text(String sql, String id) {
        return jdbcClient
                .sql(sql)
                .param(UUID.fromString(id))
                .query(String.class)
                .single();
    }

    private String createRequest(Session session, String type, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/privacy-requests"),
                "{\"type\":\"" + type + "\",\"customerId\":\"" + customerId + "\"}")));
    }

    private String customer(Session session, String name, String email) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/customers"),
                "{\"name\":\"" + name + "\",\"email\":\"" + email + "\",\"phone\":\"021 555 1234\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "Email") + "\",\"ownerId\":\""
                        + session.userId() + "\"}")));
    }

    private String lead(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                        + idByName(session, "/api/v1/enquiry-types?pageSize=100", "Installation")
                        + "\",\"sourceId\":\"" + idByName(session, "/api/v1/lead-sources?pageSize=100", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\",\"customerId\":\"" + customerId + "\"}")));
    }

    private long count(String sql, UUID tenant) {
        return jdbcClient.sql(sql).param(tenant).query(Long.class).single();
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
        return ids.getFirst();
    }
}
