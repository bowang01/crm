package nz.co.fernwork.crm.sales.quote;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class QuoteApiTests {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Pacific/Auckland"));
    private static final String VALID_UNTIL = TODAY.plusDays(30).toString();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void aQuoteSnapshotsItsLinesAndGivesTheLeadItsAmountAndStage() throws Exception {
        UUID tenant = testData.createTenant("Quote Send Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String labour = createdId(mockMvc.perform(
                admin.json(post("/api/v1/services"), "{\"name\":\"Labour\",\"unit\":\"hour\",\"unitPrice\":85}")));
        String leadId = createLead(rep, "Deck");

        send(
                        rep,
                        leadId,
                        "\"title\":\" Deck build \",\"note\":\" Includes timber \",\"lines\":["
                                + line(labour, "Labour, per hour", "1.005", "10.01") + ","
                                + line(null, "Call-out", "2", "5") + "]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value("Q-1"))
                .andExpect(jsonPath("$.title").value("Deck build"))
                .andExpect(jsonPath("$.note").value("Includes timber"))
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.issueDate").value(TODAY.toString()))
                .andExpect(jsonPath("$.validUntil").value(VALID_UNTIL))
                .andExpect(jsonPath("$.gstRate").value(0.15))
                .andExpect(jsonPath("$.subtotalExclGst").value(20.06))
                .andExpect(jsonPath("$.gstAmount").value(3.01))
                .andExpect(jsonPath("$.totalInclGst").value(23.07))
                .andExpect(jsonPath("$.lead.id").value(leadId))
                .andExpect(jsonPath("$.lead.name").value("Deck"))
                .andExpect(jsonPath("$.lead.mayOpen").value(true))
                .andExpect(jsonPath("$.customer.name").value("Mere Smith"))
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].lineNo").value(1))
                .andExpect(jsonPath("$.lines[0].serviceId").value(labour))
                .andExpect(jsonPath("$.lines[0].lineTotal").value(10.06))
                .andExpect(jsonPath("$.lines[1].serviceId").doesNotExist())
                .andExpect(jsonPath("$.lines[1].lineTotal").value(10.0));

        // The first quote moves the lead past Contacted to Quoted, the first stage that needs a quote
        mockMvc.perform(rep.as(get("/api/v1/leads/" + leadId)))
                .andExpect(jsonPath("$.amount").value(20.06))
                .andExpect(jsonPath("$.hasQuote").value(true))
                .andExpect(jsonPath("$.stage.name").value("Quoted"));
        mockMvc.perform(rep.as(get("/api/v1/leads/" + leadId + "/stage-history")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].toStage.name").value("Quoted"))
                .andExpect(jsonPath("$.items[0].amount").value(20.06));

        // A later quote replaces the amount; the lead stays where it is
        send(rep, leadId, "\"title\":\"Deck, smaller\",\"lines\":[" + line(null, "Deck", "1", "900") + "]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value("Q-2"));
        mockMvc.perform(rep.as(get("/api/v1/leads/" + leadId)))
                .andExpect(jsonPath("$.amount").value(900.0))
                .andExpect(jsonPath("$.stage.name").value("Quoted"));
        mockMvc.perform(rep.as(get("/api/v1/quotes?leadId=" + leadId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].number").value("Q-2"))
                .andExpect(jsonPath("$.items[0].totalInclGst").value(1035.0))
                .andExpect(jsonPath("$.items[1].number").value("Q-1"));
        assertThat(count("select next_quote_number from tenant_settings where tenant_id = ?", tenant))
                .isEqualTo(3);
    }

    @Test
    void numbersSkipThoseInUseAlsoByDeletedQuotes() throws Exception {
        UUID tenant = testData.createTenant("Quote Numbers Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        jdbcClient
                .sql("update tenant_settings set quote_prefix = 'DB-', next_quote_number = 7 where tenant_id = ?")
                .param(tenant)
                .update();
        String first = createLead(admin, "Fence");
        send(admin, first, simpleQuote()).andExpect(jsonPath("$.number").value("DB-7"));
        send(admin, createLead(admin, "Gate"), simpleQuote())
                .andExpect(jsonPath("$.number").value("DB-8"));
        mockMvc.perform(admin.as(delete("/api/v1/leads/" + first))).andExpect(status().isNoContent());

        jdbcClient
                .sql("update tenant_settings set next_quote_number = 7 where tenant_id = ?")
                .param(tenant)
                .update();

        send(admin, createLead(admin, "Shed"), simpleQuote())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value("DB-9"));
        assertThat(count("select next_quote_number from tenant_settings where tenant_id = ?", tenant))
                .isEqualTo(10);
    }

    @Test
    void aBusinessNotRegisteredForGstQuotesWithoutIt() throws Exception {
        UUID tenant = testData.createTenant("Quote No Gst Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        jdbcClient
                .sql("update tenant_settings set gst_registered = false, gst_number = null where tenant_id = ?")
                .param(tenant)
                .update();

        send(admin, createLead(admin, "Fence"), simpleQuote())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gstRate").value(0.0))
                .andExpect(jsonPath("$.gstAmount").value(0.0))
                .andExpect(jsonPath("$.totalInclGst").value(100.0));
    }

    @Test
    void quotesFollowTheirLeadForAccess() throws Exception {
        UUID tenant = testData.createTenant("Quote Scope Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String leadId = createLead(rep, "Deck");
        String quoteId = createdId(send(admin, leadId, simpleQuote()));

        // Made by the admin, but the rep may open the lead, so they see it
        mockMvc.perform(rep.as(get("/api/v1/quotes/" + quoteId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner.id").value(admin.userId().toString()));
        mockMvc.perform(rep.as(get("/api/v1/quotes?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(colleague.as(get("/api/v1/quotes/" + quoteId))).andExpect(status().isNotFound());
        mockMvc.perform(colleague.as(get("/api/v1/quotes?leadId=" + leadId))).andExpect(status().isNotFound());
        send(colleague, leadId, simpleQuote()).andExpect(status().isNotFound());
        changeStatus(colleague, quoteId, "ACCEPTED", 0).andExpect(status().isNotFound());

        // The maker keeps seeing their quote when the lead moves out of their scope
        String repQuote = createdId(send(rep, leadId, simpleQuote()));
        mockMvc.perform(admin.json(
                        post("/api/v1/leads/" + leadId + "/hand-over"),
                        "{\"toUserId\":\"" + colleague.userId() + "\",\"version\":" + leadVersion(admin, leadId) + "}"))
                .andExpect(status().isOk());
        mockMvc.perform(rep.as(get("/api/v1/quotes/" + repQuote)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lead.mayOpen").value(false));
        mockMvc.perform(rep.as(get("/api/v1/quotes/" + repQuote + "/pdf"))).andExpect(status().isOk());
        mockMvc.perform(rep.as(get("/api/v1/quotes/" + quoteId))).andExpect(status().isNotFound());
        // but only those who may open the lead record the customer's answer
        changeStatus(rep, repQuote, "ACCEPTED", 0).andExpect(status().isNotFound());
        changeStatus(colleague, repQuote, "ACCEPTED", 0).andExpect(status().isOk());
    }

    @Test
    void anotherTenantCannotReadOrChangeQuotes() throws Exception {
        UUID tenant = testData.createTenant("Quote Tenant A Ltd");
        UUID other = testData.createTenant("Quote Tenant B Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String leadId = createLead(admin, "Deck");
        String quoteId = createdId(send(admin, leadId, simpleQuote()));

        mockMvc.perform(stranger.as(get("/api/v1/quotes/" + quoteId))).andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(get("/api/v1/quotes?leadId=" + leadId))).andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(get("/api/v1/quotes/" + quoteId + "/pdf"))).andExpect(status().isNotFound());
        changeStatus(stranger, quoteId, "DECLINED", 0).andExpect(status().isNotFound());
        send(stranger, leadId, simpleQuote()).andExpect(status().isNotFound());
        assertThat(count("select count(*) from quotes where tenant_id = ?", other))
                .isZero();
    }

    @Test
    void theStatusRecordsTheAnswerWithTheVersion() throws Exception {
        UUID tenant = testData.createTenant("Quote Status Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String quoteId = createdId(send(rep, createLead(rep, "Deck"), simpleQuote()));

        changeStatus(rep, quoteId, "ACCEPTED", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.version").value(1));
        changeStatus(rep, quoteId, "DECLINED", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        changeStatus(rep, quoteId, "ACCEPTED", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        changeStatus(rep, quoteId, "SENT", 1).andExpect(status().isOk());
    }

    @Test
    void aClosedLeadTakesNoQuote() throws Exception {
        UUID tenant = testData.createTenant("Quote Closed Lead Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String leadId = createLead(rep, "Deck");
        mockMvc.perform(rep.json(
                        put("/api/v1/leads/" + leadId + "/stage"),
                        "{\"stageId\":\"" + idByName(rep, "/api/v1/lifecycle-stages?kind=LEAD", "$", "Disqualified")
                                + "\",\"reason\":\"Spam\",\"version\":0}"))
                .andExpect(status().isOk());

        send(rep, leadId, simpleQuote())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_CLOSED"));
        assertThat(count("select next_quote_number from tenant_settings where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    @Test
    void invalidQuotesAreRefusedAndTakeNoNumber() throws Exception {
        UUID tenant = testData.createTenant("Quote Invalid Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String hidden =
                createdId(mockMvc.perform(admin.json(post("/api/v1/services"), "{\"name\":\"Old\",\"unitPrice\":5}")));
        jdbcClient
                .sql("update services set is_active = false where tenant_id = ? and id = ?")
                .params(tenant, UUID.fromString(hidden))
                .update();
        String leadId = createLead(admin, "Deck");

        send(admin, leadId, "\"title\":\"Deck\",\"lines\":[" + line(hidden, "Old", "1", "5") + "]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(
                        admin,
                        leadId,
                        "\"title\":\"Deck\",\"lines\":["
                                + line(UUID.randomUUID().toString(), "X", "1", "5") + "]")
                .andExpect(status().isBadRequest());
        send(admin, leadId, "\"title\":\"Deck\",\"lines\":[]").andExpect(status().isBadRequest());
        send(admin, leadId, "\"title\":\"Deck\",\"lines\":[" + line(null, "X", "0", "5") + "]")
                .andExpect(status().isBadRequest());
        send(admin, leadId, "\"title\":\"Deck\",\"lines\":[" + line(null, "X", "1", "-1") + "]")
                .andExpect(status().isBadRequest());
        send(admin, leadId, "\"title\":\"Deck\",\"lines\":[" + line(null, "X", "999999999", "9999999999") + "]")
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(
                        post("/api/v1/quotes"),
                        "{\"leadId\":\"" + leadId + "\",\"validUntil\":\"" + TODAY.minusDays(1)
                                + "\",\"title\":\"Deck\",\"lines\":[" + line(null, "X", "1", "5") + "]}"))
                .andExpect(status().isBadRequest());

        assertThat(count("select next_quote_number from tenant_settings where tenant_id = ?", tenant))
                .isEqualTo(1);
        mockMvc.perform(admin.as(get("/api/v1/leads/" + leadId)))
                .andExpect(jsonPath("$.hasQuote").value(false));
    }

    @Test
    void deletingALeadDeletesItsQuotesWithTheSameTime() throws Exception {
        UUID tenant = testData.createTenant("Quote Lead Delete Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String leadId = createLead(rep, "Deck");
        String quoteId = createdId(send(rep, leadId, simpleQuote()));

        mockMvc.perform(admin.as(delete("/api/v1/leads/" + leadId))).andExpect(status().isNoContent());

        mockMvc.perform(admin.as(get("/api/v1/quotes/" + quoteId))).andExpect(status().isNotFound());
        assertThat(count("""
                        select count(*) from quotes quote
                        join leads lead on lead.tenant_id = quote.tenant_id and lead.id = quote.lead_id
                        join quote_lines line on line.tenant_id = quote.tenant_id and line.quote_id = quote.id
                        where quote.tenant_id = ? and quote.deleted_at = lead.deleted_at
                        and line.deleted_at = lead.deleted_at
                        """, tenant)).isEqualTo(1);
    }

    @Test
    void theQuoteIsAPdfWithTheBusinessTheLinesAndMacrons() throws Exception {
        UUID tenant = testData.createTenant("Quote Pdf Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        jdbcClient
                .sql("update tenant_settings set gst_number = '123-456-789', quote_terms = 'Pay within 20 days'"
                        + " where tenant_id = ?")
                .param(tenant)
                .update();
        String leadId = createLead(rep, "Deck", "Hēmi Tāmaki");
        String quoteId = createdId(send(
                rep,
                leadId,
                "\"title\":\"Deck for Ōtāhuhu\",\"lines\":[" + line(null, "Kauri decking", "1.5", "1200") + "]"));

        MvcResult result = mockMvc.perform(rep.as(get("/api/v1/quotes/" + quoteId + "/pdf")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();
        assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .startsWith("attachment")
                .contains("Quote Q-1.pdf");
        String text =
                new PdfTextExtractor(new PdfReader(result.getResponse().getContentAsByteArray())).getTextFromPage(1);
        assertThat(text)
                .contains("Quote Pdf Ltd")
                .contains("Quote Q-1")
                .contains("GST 123-456-789")
                .contains("For Hēmi Tāmaki")
                .contains("Deck for Ōtāhuhu")
                .contains("Kauri decking")
                .contains("$1,800.00")
                .contains("GST (15%)")
                .contains("$270.00")
                .contains("$2,070.00")
                .contains("Pay within 20 days");

        mockMvc.perform(colleague.as(get("/api/v1/quotes/" + quoteId + "/pdf"))).andExpect(status().isNotFound());

        UUID other = testData.createTenant("Quote Pdf Other Ltd");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        mockMvc.perform(stranger.as(get("/api/v1/quotes/" + quoteId + "/pdf"))).andExpect(status().isNotFound());
    }

    private String createLead(Session session, String name) throws Exception {
        return createLead(session, name, "Mere Smith");
    }

    private String createLead(Session session, String name, String person) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                        + idByName(session, "/api/v1/enquiry-types?pageSize=100", "$.items", "Installation")
                        + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", "Phone enquiry")
                        + "\",\"ownerId\":\"" + session.userId() + "\",\"person\":{\"name\":\"" + person + "\"}}")));
    }

    private ResultActions send(Session session, String leadId, String fields) throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/quotes"),
                "{\"leadId\":\"" + leadId + "\",\"validUntil\":\"" + VALID_UNTIL + "\"," + fields + "}"));
    }

    private ResultActions changeStatus(Session session, String id, String status, int version) throws Exception {
        return mockMvc.perform(session.json(
                put("/api/v1/quotes/" + id + "/status"),
                "{\"status\":\"" + status + "\",\"version\":" + version + "}"));
    }

    private static String simpleQuote() {
        return "\"title\":\"Job\",\"lines\":[" + line(null, "Work", "1", "100") + "]";
    }

    private static String line(String serviceId, String description, String quantity, String price) {
        return "{" + (serviceId == null ? "" : "\"serviceId\":\"" + serviceId + "\",") + "\"description\":\""
                + description + "\",\"quantity\":" + quantity + ",\"unitPrice\":" + price + "}";
    }

    private int leadVersion(Session session, String leadId) throws Exception {
        String body = mockMvc.perform(session.as(get("/api/v1/leads/" + leadId)))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.version");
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
