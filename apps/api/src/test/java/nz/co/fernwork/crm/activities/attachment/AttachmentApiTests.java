package nz.co.fernwork.crm.activities.attachment;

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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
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
class AttachmentApiTests {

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

    @Test
    void filesAreUploadedListedDownloadedAndShownOnACustomerALeadAndAProject() throws Exception {
        UUID tenant = testData.createTenant("Attachment Records Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);
        byte[] photo = UploadedFileTests.png(1600, 800);
        byte[] pdf = "%PDF-1.7 the signed quote".getBytes();

        String photoId = createdId(upload(rep, "customerId", customerId, "front.png", photo));
        String pdfId = createdId(upload(rep, "leadId", leadId, "Signed quote.pdf", pdf));
        createdId(upload(rep, "projectId", projectId, "plan.pdf", pdf));

        mockMvc.perform(rep.as(get("/api/v1/attachments?customerId=" + customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(photoId))
                .andExpect(jsonPath("$.items[0].fileName").value("front.png"))
                .andExpect(jsonPath("$.items[0].contentType").value("image/png"))
                .andExpect(jsonPath("$.items[0].sizeBytes").value(photo.length))
                .andExpect(jsonPath("$.items[0].hasThumbnail").value(true))
                .andExpect(jsonPath("$.items[0].leadId").doesNotExist())
                .andExpect(
                        jsonPath("$.items[0].uploadedBy.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.items[0].canDelete").value(true));
        mockMvc.perform(rep.as(get("/api/v1/attachments?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(pdfId))
                .andExpect(jsonPath("$.items[0].hasThumbnail").value(false))
                .andExpect(jsonPath("$.items[0].customerId").value(customerId));
        mockMvc.perform(rep.as(get("/api/v1/attachments?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(1));

        // The original comes back byte for byte, always as a download
        byte[] downloaded = mockMvc.perform(rep.as(get("/api/v1/attachments/" + photoId + "/content")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment;")))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(downloaded).isEqualTo(photo);
        mockMvc.perform(rep.as(get("/api/v1/attachments/" + pdfId + "/content")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("Signed")));

        // A photo has a small JPEG; another file has none
        byte[] thumbnail = mockMvc.perform(rep.as(get("/api/v1/attachments/" + photoId + "/thumbnail")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(thumbnail));
        assertThat(image.getWidth()).isEqualTo(640);
        mockMvc.perform(rep.as(get("/api/v1/attachments/" + pdfId + "/thumbnail")))
                .andExpect(status().isNotFound());
    }

    @Test
    void theNameFromTheBrowserNeverReachesTheStoragePath() throws Exception {
        UUID tenant = testData.createTenant("Attachment Names Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Kiri Tane");

        String id = createdId(upload(rep, "customerId", customerId, "..\\..\\etc/passwd\u0000.pdf", pdfBytes()));

        mockMvc.perform(rep.as(get("/api/v1/attachments?customerId=" + customerId)))
                .andExpect(jsonPath("$.items[0].fileName").value("passwd.pdf"));
        String key = jdbcClient
                .sql("select storage_key from attachments where id = ?")
                .param(UUID.fromString(id))
                .query(String.class)
                .single();
        assertThat(key).startsWith(tenant + "/").doesNotContain("passwd");
        assertThat(Files.exists(Path.of(filesRoot, key))).isTrue();
    }

    @Test
    void theInputIsChecked() throws Exception {
        UUID tenant = testData.createTenant("Attachment Invalid Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = customer(rep, "Hemi Ngata");
        String leadId = lead(rep, "Deck", customerId);

        // None, or two, of the three ids
        mockMvc.perform(rep.as(multipart("/api/v1/attachments").file(part("a.pdf", pdfBytes()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(rep.as(multipart("/api/v1/attachments")
                        .file(part("a.pdf", pdfBytes()))
                        .param("customerId", customerId)
                        .param("leadId", leadId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(rep.as(multipart("/api/v1/attachments").param("customerId", customerId)))
                .andExpect(status().isBadRequest());
        // Empty, wrong type, not what the extension says, too big
        upload(rep, "customerId", customerId, "empty.pdf", new byte[0])
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        upload(rep, "customerId", customerId, "logo.svg", "<svg/>".getBytes())
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("FILE_TYPE_NOT_ALLOWED"));
        upload(rep, "customerId", customerId, "fake.png", "<html>".getBytes())
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("FILE_TYPE_NOT_ALLOWED"));
        upload(rep, "customerId", customerId, "big.pdf", new byte[20 * 1024 * 1024 + 1])
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
        // Paging limits
        mockMvc.perform(rep.as(get("/api/v1/attachments?customerId=" + customerId + "&page=0")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/attachments")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        // Nothing was saved by the refused ones, and no file was written
        assertThat(count("select count(*) from attachments where tenant_id = ?", tenant))
                .isZero();
        Path tenantFolder = Path.of(filesRoot, tenant.toString());
        assertThat(Files.exists(tenantFolder)).isFalse();
    }

    @Test
    void aRepWithOwnScopeCannotUseTheRecordsOfAColleague() throws Exception {
        UUID tenant = testData.createTenant("Attachment Scope Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);
        String onLead = createdId(upload(rep, "leadId", leadId, "private.pdf", pdfBytes()));

        for (String[] record :
                List.of(new String[] {"customerId", customerId}, new String[] {"leadId", leadId}, new String[] {
                    "projectId", projectId
                })) {
            mockMvc.perform(colleague.as(get("/api/v1/attachments?" + record[0] + "=" + record[1])))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
            upload(colleague, record[0], record[1], "sneaky.pdf", pdfBytes()).andExpect(status().isNotFound());
        }
        // The file follows its lead: the colleague cannot read or delete it by id either
        mockMvc.perform(colleague.as(get("/api/v1/attachments/" + onLead + "/content")))
                .andExpect(status().isNotFound());
        mockMvc.perform(colleague.as(get("/api/v1/attachments/" + onLead + "/thumbnail")))
                .andExpect(status().isNotFound());
        mockMvc.perform(colleague.as(delete("/api/v1/attachments/" + onLead))).andExpect(status().isNotFound());
        // Admin reaches all
        mockMvc.perform(admin.as(get("/api/v1/attachments?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1));
        mockMvc.perform(admin.as(get("/api/v1/attachments/" + onLead + "/content")))
                .andExpect(status().isOk());
        assertThat(count("select count(*) from attachments where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    @Test
    void theUploaderOrAnAdminDeletesAFileAndItsAuditIsWrittenButTheContentStays() throws Exception {
        UUID tenant = testData.createTenant("Attachment Delete Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Ben Cooper");
        String first = createdId(upload(rep, "customerId", customerId, "one.png", UploadedFileTests.png(10, 10)));
        String second = createdId(upload(admin, "customerId", customerId, "two.pdf", pdfBytes()));
        String key = jdbcClient
                .sql("select storage_key from attachments where id = ?")
                .param(UUID.fromString(first))
                .query(String.class)
                .single();

        mockMvc.perform(admin.as(get("/api/v1/attachments?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(rep.as(delete("/api/v1/attachments/" + first))).andExpect(status().isNoContent());
        mockMvc.perform(admin.as(delete("/api/v1/attachments/" + second))).andExpect(status().isNoContent());

        mockMvc.perform(rep.as(get("/api/v1/attachments?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(rep.as(get("/api/v1/attachments/" + first + "/content")))
                .andExpect(status().isNotFound());
        mockMvc.perform(rep.as(delete("/api/v1/attachments/" + first))).andExpect(status().isNotFound());
        assertThat(count("select count(*) from attachments where tenant_id = ? and deleted_at is not null", tenant))
                .isEqualTo(2);
        assertThat(count("select count(*) from audit_logs where tenant_id = ? and action = 'DELETE'", tenant))
                .isEqualTo(2);
        // The purge of Sprint 10 removes the content, not the delete
        assertThat(Files.exists(Path.of(filesRoot, key))).isTrue();
    }

    @Test
    void deletingALeadDeletesItsFilesAlsoThoseOfColleaguesAndACustomerDeletionTakesTheOthers() throws Exception {
        UUID tenant = testData.createTenant("Attachment Cascade Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Ben Cooper");
        String leadId = lead(rep, "Shed", customerId);
        String onCustomer = createdId(upload(rep, "customerId", customerId, "customer.pdf", pdfBytes()));
        upload(rep, "leadId", leadId, "mine.pdf", pdfBytes()).andExpect(status().isCreated());
        upload(admin, "leadId", leadId, "admins.pdf", pdfBytes()).andExpect(status().isCreated());

        mockMvc.perform(rep.as(delete("/api/v1/leads/" + leadId))).andExpect(status().isNoContent());

        assertThat(count(
                        "select count(*) from attachments where tenant_id = ? and deleted_at is not null and lead_id is not null",
                        tenant))
                .isEqualTo(2);
        mockMvc.perform(rep.as(get("/api/v1/attachments?customerId=" + customerId)))
                .andExpect(jsonPath("$.items[0].id").value(onCustomer));

        mockMvc.perform(admin.as(delete("/api/v1/customers/" + customerId))).andExpect(status().isNoContent());
        assertThat(count("select count(*) from attachments where tenant_id = ? and deleted_at is null", tenant))
                .isZero();
    }

    @Test
    void winningALeadLinksItsFilesToTheNewProjectAndTheyStayOnTheLead() throws Exception {
        UUID tenant = testData.createTenant("Attachment Win Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Hana Reid");
        String leadId = lead(rep, "Deck", customerId);
        upload(rep, "leadId", leadId, "before.pdf", pdfBytes()).andExpect(status().isCreated());
        upload(admin, "leadId", leadId, "admin-before.pdf", pdfBytes()).andExpect(status().isCreated());
        upload(rep, "customerId", customerId, "customer-only.pdf", pdfBytes()).andExpect(status().isCreated());

        mockMvc.perform(rep.json(
                        post("/api/v1/leads/" + leadId + "/win"),
                        "{\"projectName\":\"Deck build\",\"amount\":100,\"version\":0}"))
                .andExpect(status().isOk());
        String projectId = jdbcClient
                .sql("select id from projects where tenant_id = ? and lead_id = ?")
                .params(tenant, UUID.fromString(leadId))
                .query(UUID.class)
                .single()
                .toString();

        mockMvc.perform(rep.as(get("/api/v1/attachments?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(rep.as(get("/api/v1/attachments?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(rep.as(get("/api/v1/attachments?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1));
        upload(rep, "projectId", projectId, "after.pdf", pdfBytes()).andExpect(status().isCreated());
        mockMvc.perform(rep.as(get("/api/v1/attachments?projectId=" + projectId)))
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(rep.as(get("/api/v1/attachments?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void otherTenantsCannotReadOrChangeFiles() throws Exception {
        UUID tenant = testData.createTenant("Attachment Tenant A Ltd");
        UUID other = testData.createTenant("Attachment Tenant B Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);
        String fileId = createdId(upload(rep, "customerId", customerId, "secret.png", UploadedFileTests.png(5, 5)));

        for (String[] record :
                List.of(new String[] {"customerId", customerId}, new String[] {"leadId", leadId}, new String[] {
                    "projectId", projectId
                })) {
            mockMvc.perform(stranger.as(get("/api/v1/attachments?" + record[0] + "=" + record[1])))
                    .andExpect(status().isNotFound());
            upload(stranger, record[0], record[1], "intruder.pdf", pdfBytes()).andExpect(status().isNotFound());
        }
        mockMvc.perform(stranger.as(get("/api/v1/attachments/" + fileId + "/content")))
                .andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(get("/api/v1/attachments/" + fileId + "/thumbnail")))
                .andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(delete("/api/v1/attachments/" + fileId))).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(get("/api/v1/attachments?customerId=" + customerId)))
                .andExpect(jsonPath("$.total").value(1));
    }

    private static byte[] pdfBytes() {
        return "%PDF-1.7 test".getBytes();
    }

    private static MockMultipartFile part(String name, byte[] content) {
        return new MockMultipartFile("file", name, "application/octet-stream", content);
    }

    private ResultActions upload(Session session, String recordKey, String recordId, String name, byte[] content)
            throws Exception {
        return mockMvc.perform(session.as(
                multipart("/api/v1/attachments").file(part(name, content)).param(recordKey, recordId)));
    }

    private String customer(Session session, String name) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/customers"),
                "{\"name\":\"" + name + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\"}")));
    }

    private String lead(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                        + idByName(session, "/api/v1/enquiry-types?pageSize=100", "$.items", "Installation")
                        + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\",\"customerId\":\"" + customerId + "\"}")));
    }

    private String project(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/projects"), "{\"customerId\":\"" + customerId + "\",\"name\":\"" + name + "\"}")));
    }

    private long count(String sql, UUID tenant) {
        return jdbcClient.sql(sql).param(tenant).query(Long.class).single();
    }

    private static String createdId(ResultActions result) throws Exception {
        String body =
                result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String idByName(Session session, String url, String root, String name) throws Exception {
        String body = mockMvc.perform(session.as(get(url)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(body, root + "[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }
}
