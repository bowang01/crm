package nz.co.fernwork.crm.imports.importjob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

@IntegrationTest
class ImportJobApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void goodRowsAreAddedBadOnesAreSkippedAndReportedWithoutTheirValues() throws Exception {
        UUID tenant = testData.createTenant("Import Customers Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String email = sourceId(admin, "Email");
        customer(admin, "Existing Person", "existing@example.co.nz", email);
        // A byte order mark, a quoted comma, a multi-line cell, a column that is ignored and a macron
        String csv = "\uFEFFName,Company Name,Phone,Email,City,Postcode,Remark,Ignored\n"
                + "Aroha Smith,Smith Builders,021 555 1234,aroha@example.co.nz,Auckland,1010,Likes decks,x\n"
                + ",No Name Ltd,,noname@example.co.nz,,,,\n"
                + "Bad Email,,,not-an-email,,,,\n"
                + "Taken,,,Existing@Example.co.nz,,,,\n"
                + "\"Hemi, Ngata\",,,hemi@example.co.nz,,,,\n"
                + "Aroha Again,,,AROHA@example.co.nz,,,,\n"
                + "Bad Phone,,call me,,,,,\n"
                + "Bad Post,,,,,12,,\n"
                + "Kiri T\u0101ne,,,,,,\"line one\nline two\",\n";

        String body = importCustomers(
                        admin,
                        "people.csv",
                        csv,
                        email,
                        "Trade show list",
                        admin.userId().toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.entityType").value("CUSTOMER"))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.fileName").value("people.csv"))
                .andExpect(jsonPath("$.totalRows").value(9))
                .andExpect(jsonPath("$.importedRows").value(3))
                .andExpect(jsonPath("$.failedRows").value(6))
                .andExpect(jsonPath("$.completedAt").exists())
                .andExpect(jsonPath("$.errors.length()").value(6))
                .andExpect(jsonPath("$.errors[0].row").value(3))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"))
                .andExpect(jsonPath("$.errors[1].row").value(4))
                .andExpect(jsonPath("$.errors[1].field").value("email"))
                .andExpect(jsonPath("$.errors[1].code").value("INVALID_VALUE"))
                .andExpect(jsonPath("$.errors[2].row").value(5))
                .andExpect(jsonPath("$.errors[2].field").value("email"))
                .andExpect(jsonPath("$.errors[2].code").value("DUPLICATE_EMAIL"))
                .andExpect(jsonPath("$.errors[3].row").value(7))
                .andExpect(jsonPath("$.errors[3].code").value("DUPLICATE_EMAIL"))
                .andExpect(jsonPath("$.errors[4].row").value(8))
                .andExpect(jsonPath("$.errors[4].field").value("phone"))
                .andExpect(jsonPath("$.errors[4].code").value("INVALID_VALUE"))
                .andExpect(jsonPath("$.errors[5].row").value(9))
                .andExpect(jsonPath("$.errors[5].field").value("postcode"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String jobId = JsonPath.read(body, "$.id");

        // The rows that were good, with the source, the owner and the details of the file
        assertThat(count("select count(*) from customers where tenant_id = ? and deleted_at is null", tenant))
                .isEqualTo(4);
        Map<String, Object> aroha = jdbcClient
                .sql("select company_name, phone, city, postcode, remark, source_detail, owner_id,"
                        + " privacy_notice_status from customers where tenant_id = ? and email = ?")
                .params(tenant, "aroha@example.co.nz")
                .query()
                .singleRow();
        assertThat(aroha)
                .containsEntry("company_name", "Smith Builders")
                .containsEntry("phone", "021 555 1234")
                .containsEntry("city", "Auckland")
                .containsEntry("postcode", "1010")
                .containsEntry("remark", "Likes decks")
                .containsEntry("source_detail", "Trade show list")
                .containsEntry("owner_id", admin.userId())
                .containsEntry("privacy_notice_status", "NOT_REQUIRED");
        assertThat(count("select count(*) from customers where tenant_id = ? and name = 'Hemi, Ngata'", tenant))
                .isEqualTo(1);
        assertThat(jdbcClient
                        .sql("select remark from customers where tenant_id = ? and name = ?")
                        .params(tenant, "Kiri T\u0101ne")
                        .query(String.class)
                        .single())
                .isEqualTo("line one\nline two");
        // Bad rows left nothing behind
        assertThat(count(
                        "select count(*) from customers where tenant_id = ? and name in"
                                + " ('Bad Email','Taken','Aroha Again','Bad Phone','Bad Post')",
                        tenant))
                .isZero();

        // The kept report names rows, fields and codes, never what was in the cells
        String report = jdbcClient
                .sql("select errors::text from import_jobs where tenant_id = ? and id = ?")
                .params(tenant, UUID.fromString(jobId))
                .query(String.class)
                .single();
        assertThat(report)
                .contains("DUPLICATE_EMAIL")
                .doesNotContain("Aroha", "example.co.nz", "not-an-email", "call me", "Bad ", "Smith");
        assertThat(count("select count(*) from audit_logs where tenant_id = ? and action = 'IMPORT'", tenant))
                .isEqualTo(1);
        String details = jdbcClient
                .sql("select details::text from audit_logs where tenant_id = ? and action = 'IMPORT'")
                .param(tenant)
                .query(String.class)
                .single();
        assertThat((Integer) JsonPath.read(details, "$.imported")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(details, "$.failed")).isEqualTo(6);
        assertThat(details).doesNotContain("Aroha", "example.co.nz");

        mockMvc.perform(admin.as(get("/api/v1/imports")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(jobId))
                .andExpect(jsonPath("$.items[0].importedRows").value(3))
                .andExpect(jsonPath("$.items[0].errors.length()").value(6));
    }

    @Test
    void aThirdPartySourceMakesTheCustomersNeedAPrivacyNoticeAndWithoutAnOwnerTheyAreEnquiriesOnly() throws Exception {
        UUID tenant = testData.createTenant("Import Source Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        importCustomers(
                        admin,
                        "bought.csv",
                        "name,email\nAroha Smith,aroha@example.co.nz\n",
                        sourceId(admin, "Referral"),
                        null,
                        null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.importedRows").value(1));
        importCustomers(
                        admin,
                        "own.csv",
                        "name,email\nHemi Ngata,hemi@example.co.nz\n",
                        sourceId(admin, "Email"),
                        null,
                        null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.importedRows").value(1));

        Map<String, Object> third = jdbcClient
                .sql("select privacy_notice_status, owner_id from customers where tenant_id = ? and email = ?")
                .params(tenant, "aroha@example.co.nz")
                .query()
                .singleRow();
        assertThat(third).containsEntry("privacy_notice_status", "PENDING").containsEntry("owner_id", null);
        Map<String, Object> own = jdbcClient
                .sql("select privacy_notice_status, owner_id from customers where tenant_id = ? and email = ?")
                .params(tenant, "hemi@example.co.nz")
                .query()
                .singleRow();
        assertThat(own).containsEntry("privacy_notice_status", "NOT_REQUIRED").containsEntry("owner_id", null);
        mockMvc.perform(admin.as(get("/api/v1/imports")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].fileName").value("own.csv"));
    }

    @Test
    void aFileThatCannotBeReadOrAParameterThatIsWrongIsRefusedAndNothingIsSaved() throws Exception {
        UUID tenant = testData.createTenant("Import Invalid Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String source = sourceId(admin, "Email");

        for (String bad : List.of(
                "",
                "email,city\na@example.co.nz,Auckland\n",
                "name,Name\nA,B\n",
                "name,remark\nAroha,\"never closed\n",
                rows(2001))) {
            importCustomers(admin, "bad.csv", bad, source, null, null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        // Over 2 MB
        byte[] big = ("name\n" + "x".repeat(2 * 1024 * 1024)).getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(admin.as(upload(big, "big.csv").param("sourceId", source)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        // Missing or wrong parameters, and no file at all
        mockMvc.perform(admin.as(upload("name\nA\n".getBytes(StandardCharsets.UTF_8), "a.csv")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(upload("name\nA\n".getBytes(StandardCharsets.UTF_8), "a.csv")
                        .param("sourceId", "not-a-uuid")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(upload("name\nA\n".getBytes(StandardCharsets.UTF_8), "a.csv")
                        .param("sourceId", source)
                        .param("sourceDetail", "d".repeat(301))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(upload("name\nA\n".getBytes(StandardCharsets.UTF_8), "a.csv")
                        .param("sourceId", source)
                        .param("ownerId", "nobody")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(multipart("/api/v1/imports/customers").param("sourceId", source)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/imports?page=0"))).andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/imports?pageSize=101"))).andExpect(status().isBadRequest());
        assertThat(count("select count(*) from import_jobs where tenant_id = ?", tenant))
                .isZero();
        assertThat(count("select count(*) from customers where tenant_id = ?", tenant))
                .isZero();

        // A source that does not exist refuses the whole request at the first row
        importCustomers(admin, "a.csv", "name\nAroha\n", UUID.randomUUID().toString(), null, null)
                .andExpect(status().isBadRequest());
        assertThat(count("select count(*) from customers where tenant_id = ?", tenant))
                .isZero();
        // A file with only a header is an import of nothing
        importCustomers(admin, "empty.csv", "name,email\n", source, null, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalRows").value(0))
                .andExpect(jsonPath("$.errors.length()").value(0));
        // The name of the upload loses its folders
        importCustomers(admin, "C:\\Users\\me\\..\\list.csv", "name\nAroha\n", source, null, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("list.csv"));
    }

    @Test
    void onlyAdminsAndRolesThatManageSettingsMayImport() throws Exception {
        UUID tenant = testData.createTenant("Import Roles Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session manager = testSessions.signInNewMember(tenant, "Manager");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String source = sourceId(admin, "Email");
        importCustomers(admin, "one.csv", "name\nAroha\n", source, null, null).andExpect(status().isCreated());

        for (Session member : List.of(manager, rep)) {
            importCustomers(member, "two.csv", "name\nHemi\n", source, null, null)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mockMvc.perform(member.as(get("/api/v1/imports")))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        assertThat(count("select count(*) from customers where tenant_id = ?", tenant))
                .isEqualTo(1);
        assertThat(count("select count(*) from import_jobs where tenant_id = ?", tenant))
                .isEqualTo(1);

        // The switch to manage settings opens it to a role that is not admin
        jdbcClient
                .sql("update roles set can_manage_settings = true where tenant_id = ? and name = 'Manager'")
                .param(tenant)
                .update();
        importCustomers(manager, "three.csv", "name\nMere\n", source, null, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.importedRows").value(1));
        mockMvc.perform(manager.as(get("/api/v1/imports")))
                .andExpect(jsonPath("$.total").value(2));
        importCustomers(rep, "four.csv", "name\nKiri\n", source, null, null).andExpect(status().isForbidden());
    }

    @Test
    void otherTenantsDoNotSeeTheImportsEmailsSourcesOrPeopleOfATenant() throws Exception {
        UUID tenant = testData.createTenant("Import Tenant A Ltd");
        UUID other = testData.createTenant("Import Tenant B Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String csv = "name,email\nAroha Smith,aroha@example.co.nz\n";
        importCustomers(admin, "a.csv", csv, sourceId(admin, "Email"), null, null)
                .andExpect(status().isCreated());

        // The other tenant sees nothing of it, and the same email is not a duplicate there
        mockMvc.perform(stranger.as(get("/api/v1/imports")))
                .andExpect(jsonPath("$.total").value(0));
        importCustomers(stranger, "b.csv", csv, sourceId(stranger, "Email"), null, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.importedRows").value(1))
                .andExpect(jsonPath("$.failedRows").value(0));
        mockMvc.perform(admin.as(get("/api/v1/imports")))
                .andExpect(jsonPath("$.total").value(1));
        mockMvc.perform(stranger.as(get("/api/v1/imports")))
                .andExpect(jsonPath("$.total").value(1));

        // A source or an owner of tenant A cannot be used in tenant B: the request is refused and nothing is added
        importCustomers(stranger, "c.csv", "name\nHemi Ngata\n", sourceId(admin, "Email"), null, null)
                .andExpect(status().isBadRequest());
        importCustomers(
                        stranger,
                        "d.csv",
                        "name\nHemi Ngata\n",
                        sourceId(stranger, "Email"),
                        null,
                        admin.userId().toString())
                .andExpect(status().is4xxClientError());
        assertThat(count("select count(*) from customers where tenant_id = ? and name = 'Hemi Ngata'", other))
                .isZero();
        assertThat(count("select count(*) from customers where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    // ---- Helpers ----

    private static String rows(int count) {
        StringBuilder csv = new StringBuilder("name\n");
        for (int i = 0; i < count; i++) {
            csv.append("Person ").append(i).append('\n');
        }
        return csv.toString();
    }

    private static MockMultipartHttpServletRequestBuilder upload(byte[] content, String fileName) {
        return multipart("/api/v1/imports/customers")
                .file(new MockMultipartFile("file", fileName, "text/csv", content));
    }

    private ResultActions importCustomers(
            Session session, String fileName, String csv, String sourceId, String sourceDetail, String ownerId)
            throws Exception {
        MockMultipartHttpServletRequestBuilder request =
                upload(csv.getBytes(StandardCharsets.UTF_8), fileName).param("sourceId", sourceId);
        if (sourceDetail != null) {
            request.param("sourceDetail", sourceDetail);
        }
        if (ownerId != null) {
            request.param("ownerId", ownerId);
        }
        return mockMvc.perform(session.as(request));
    }

    private void customer(Session session, String name, String email, String sourceId) throws Exception {
        mockMvc.perform(session.json(
                        post("/api/v1/customers"),
                        "{\"name\":\"" + name + "\",\"email\":\"" + email + "\",\"sourceId\":\"" + sourceId
                                + "\",\"ownerId\":\"" + session.userId() + "\"}"))
                .andExpect(status().isCreated());
    }

    private String sourceId(Session session, String name) throws Exception {
        String body = mockMvc.perform(session.as(get("/api/v1/lead-sources?pageSize=100")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(body, "$.items[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }

    private long count(String sql, UUID tenant) {
        return jdbcClient.sql(sql).param(tenant).query(Long.class).single();
    }
}
