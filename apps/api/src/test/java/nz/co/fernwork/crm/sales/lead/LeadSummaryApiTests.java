package nz.co.fernwork.crm.sales.lead;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class LeadSummaryApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void theSummaryCountsOpenQuotesWinsAndFollowUpsOfTheLeadsTheMemberMayOpen() throws Exception {
        UUID tenant = testData.createTenant("Lead Summary Ltd");
        UUID other = testData.createTenant("Lead Summary Other Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String deck = lead(rep, "Deck", "Email");
        String fence = lead(rep, "Fence", "Email");
        String shed = lead(rep, "Shed", "Email");
        String gate = lead(rep, "Gate", "Email");
        String won = lead(rep, "Won job", "Email");
        String won2 = lead(rep, "Old won job", "Email");
        String lost = lead(rep, "Lost job", "Email");
        lead(colleague, "Colleague job", "Email");
        lead(stranger, "Other tenant job", "Email");

        // Deck is quoted at Contacted; Fence missed its close date; Shed is the longest wait at the first stage
        jdbcClient
                .sql("update leads set stage_id = ?, amount = 1500 where id = ?")
                .params(stageId(rep, "Contacted"), UUID.fromString(deck))
                .update();
        jdbcClient
                .sql("update leads set expected_close_date = current_date - 3 where id = ?")
                .param(UUID.fromString(fence))
                .update();
        jdbcClient
                .sql("update leads set created_at = created_at - interval '5 days' where id = ?")
                .param(UUID.fromString(shed))
                .update();
        close(gate, "Disqualified", "null");
        close(won, "Won", "now()");
        close(won2, "Won", "now() - interval '90 days'");
        close(lost, "Lost", "now()");
        jdbcClient
                .sql("update leads set amount = 2000 where id in (?, ?)")
                .params(UUID.fromString(won), UUID.fromString(won2))
                .update();

        mockMvc.perform(rep.as(get("/api/v1/leads/summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openQuotesAmount").value(1500.0))
                .andExpect(jsonPath("$.openQuotesCount").value(1))
                // Won this month counts only the recent win (and the test month always contains now())
                .andExpect(jsonPath("$.wonThisMonthCount").value(1))
                .andExpect(jsonPath("$.wonThisMonthAmount").value(2000.0))
                .andExpect(jsonPath("$.wonCount").value(2))
                .andExpect(jsonPath("$.lostCount").value(1))
                .andExpect(jsonPath("$.stages[*].name").value(contains("New", "Contacted", "Quoted", "Negotiation")))
                .andExpect(jsonPath("$.stages[0].count").value(2))
                .andExpect(jsonPath("$.stages[1].amount").value(1500.0))
                .andExpect(jsonPath("$.followUpCount").value(2))
                .andExpect(jsonPath("$.followUps[*].lead.name").value(contains("Fence", "Shed")))
                .andExpect(jsonPath("$.followUps[0].reason").value("CLOSE_DATE_MISSED"))
                .andExpect(jsonPath("$.followUps[1].reason").value("WAITING"));

        // A rep sees only their own leads, an admin the whole business, another tenant nothing of it
        mockMvc.perform(colleague.as(get("/api/v1/leads/summary")))
                .andExpect(jsonPath("$.openQuotesCount").value(0))
                .andExpect(jsonPath("$.wonCount").value(0))
                .andExpect(jsonPath("$.followUpCount").value(1))
                .andExpect(jsonPath("$.followUps[0].lead.name").value("Colleague job"));
        mockMvc.perform(admin.as(get("/api/v1/leads/summary")))
                .andExpect(jsonPath("$.openQuotesCount").value(1))
                .andExpect(jsonPath("$.wonCount").value(2))
                .andExpect(jsonPath("$.followUpCount").value(3));
        mockMvc.perform(stranger.as(get("/api/v1/leads/summary")))
                .andExpect(jsonPath("$.openQuotesCount").value(0))
                .andExpect(jsonPath("$.wonCount").value(0))
                .andExpect(jsonPath("$.followUps[*].lead.name").value(contains("Other tenant job")));
        mockMvc.perform(get("/api/v1/leads/summary")).andExpect(status().isUnauthorized());
    }

    @Test
    void aBusinessWithoutLeadsHasAnEmptySummary() throws Exception {
        UUID tenant = testData.createTenant("Lead Summary Empty Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.as(get("/api/v1/leads/summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openQuotesAmount").value(0))
                .andExpect(jsonPath("$.wonThisMonthCount").value(0))
                .andExpect(jsonPath("$.followUpCount").value(0))
                .andExpect(jsonPath("$.followUps.length()").value(0))
                .andExpect(jsonPath("$.stages.length()").value(4));
    }

    /** Moves a lead to a closing stage without the quote and reason rules, as a stored fact. */
    private void close(String leadId, String stageName, String closedAt) throws Exception {
        UUID stage = jdbcClient
                .sql("select id from lifecycle_stages where name = ? and kind = 'LEAD' and tenant_id = ("
                        + "select tenant_id from leads where id = ?)")
                .params(stageName, UUID.fromString(leadId))
                .query(UUID.class)
                .single();
        jdbcClient
                .sql("update leads set stage_id = ?, closed_at = " + closedAt + " where id = ?")
                .params(stage, UUID.fromString(leadId))
                .update();
    }

    private String lead(Session session, String name, String source) throws Exception {
        String json = mockMvc.perform(session.json(
                        post("/api/v1/leads"),
                        "{\"name\":\"" + name + "\",\"enquiryTypeId\":\"" + idByName(session, "enquiry-types", name)
                                + "\",\"sourceId\":\"" + idByName(session, "lead-sources", source)
                                + "\",\"ownerId\":\"" + session.userId() + "\",\"person\":{\"name\":\"Ana\"}}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private UUID stageId(Session session, String name) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/lifecycle-stages?kind=LEAD")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(json, "$[?(@.name == '" + name + "')].id");
        return UUID.fromString(ids.getFirst());
    }

    /** The id of the first enquiry type or source (the leads here do not care which), or of the named source. */
    private String idByName(Session session, String resource, String name) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/" + resource + "?pageSize=100")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> named = JsonPath.read(json, "$.items[?(@.name == '" + name + "')].id");
        if (!named.isEmpty()) {
            return named.getFirst();
        }
        List<String> all = JsonPath.read(json, "$.items[*].id");
        return all.getFirst();
    }
}
