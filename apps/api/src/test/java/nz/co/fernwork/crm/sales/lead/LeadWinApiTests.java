package nz.co.fernwork.crm.sales.lead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class LeadWinApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void winningCreatesTheProjectMovesTheCustomerAndLinksTheQuotes() throws Exception {
        UUID tenant = testData.createTenant("Win Lead Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        // A colleague owns the customer; the project still belongs to the lead's owner
        String customerId = createdId(mockMvc.perform(admin.json(
                post("/api/v1/customers"),
                "{\"name\":\"Aroha Smith\",\"sourceId\":\""
                        + idByName(admin, "/api/v1/lead-sources?pageSize=100", "$.items", "Email") + "\",\"ownerId\":\""
                        + admin.userId() + "\"}")));
        // The admin may create leads for the rep, on a customer the rep cannot open
        String leadId = createdId(mockMvc.perform(admin.json(
                post("/api/v1/leads"),
                lead(rep, "Deck") + ",\"customerId\":\"" + customerId + "\",\"siteAddress\":\"1 Queen St\","
                        + "\"description\":\"Kauri deck\"}")));
        String quoteId = createdId(
                mockMvc.perform(
                        rep.json(
                                post("/api/v1/quotes"),
                                "{\"leadId\":\"" + leadId + "\",\"validUntil\":\""
                                        + LocalDate.now(ZoneId.of("Pacific/Auckland"))
                                                .plusDays(30)
                                        + "\",\"title\":\"Deck\",\"lines\":[{\"description\":\"Deck\",\"quantity\":1,\"unitPrice\":5000}]}")));

        win(rep, leadId, "{\"projectName\":\" Deck build \",\"amount\":4800,\"dueDate\":\"2027-03-01\",\"version\":1}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.outcome").value("WON"))
                .andExpect(jsonPath("$.amount").value(4800.0))
                .andExpect(jsonPath("$.closedAt").exists())
                .andExpect(jsonPath("$.project.name").value("Deck build"));

        Map<String, Object> project = jdbcClient
                .sql("""
                        select project.*, stage.name as stage_name from projects project
                        join lifecycle_stages stage on stage.tenant_id = project.tenant_id and stage.id = project.stage_id
                        where project.tenant_id = ? and project.lead_id = ?
                        """)
                .params(tenant, UUID.fromString(leadId))
                .query()
                .singleRow();
        assertThat(project)
                .containsEntry("name", "Deck build")
                .containsEntry("customer_id", UUID.fromString(customerId))
                .containsEntry("owner_id", rep.userId())
                .containsEntry("description", "Kauri deck")
                .containsEntry("site_address", "1 Queen St")
                .containsEntry("due_date", java.sql.Date.valueOf("2027-03-01"));
        assertThat((BigDecimal) project.get("amount")).isEqualByComparingTo("4800");
        assertThat(project.get("stage_name"))
                .isEqualTo(jdbcClient.sql("""
                                select name from lifecycle_stages where tenant_id = ? and kind = 'PROJECT'
                                and outcome is null order by position limit 1
                                """).param(tenant).query(String.class).single());
        assertThat(count("""
                        select count(*) from customers customer
                        join tenant_settings settings on settings.tenant_id = customer.tenant_id
                        where customer.tenant_id = ? and customer.stage_id = settings.won_customer_stage_id
                        """, tenant)).isEqualTo(1);
        assertThat(jdbcClient
                        .sql("select project_id from quotes where tenant_id = ? and id = ?")
                        .params(tenant, UUID.fromString(quoteId))
                        .query(UUID.class)
                        .single())
                .isEqualTo(project.get("id"));
        mockMvc.perform(rep.as(get("/api/v1/leads/" + leadId + "/stage-history")))
                .andExpect(jsonPath("$.items[0].toStage.name").value("Won"))
                .andExpect(jsonPath("$.items[0].amount").value(4800.0));

        // A won lead cannot be won again, corrected or deleted; its customer has an unfinished project
        win(rep, leadId, "{\"projectName\":\"Again\",\"amount\":1,\"version\":2}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_CLOSED"));
        mockMvc.perform(admin.as(delete("/api/v1/customers/" + customerId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_HAS_OPEN_WORK"));
        assertThat(count("select count(*) from projects where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    @Test
    void aLeadIsWonWithoutAQuoteFromAnyOpenStage() throws Exception {
        UUID tenant = testData.createTenant("Win No Quote Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String leadId = createdId(mockMvc.perform(
                rep.json(post("/api/v1/leads"), lead(rep, "Fence") + ",\"person\":{\"name\":\"Mere\"}}")));

        win(rep, leadId, "{\"projectName\":\"Fence\",\"amount\":0,\"version\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.outcome").value("WON"))
                .andExpect(jsonPath("$.project.name").value("Fence"));
    }

    @Test
    void winningChecksTheVersionTheRequestAndTheLeadsReach() throws Exception {
        UUID tenant = testData.createTenant("Win Checks Ltd");
        UUID other = testData.createTenant("Win Checks Other Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String leadId = createdId(mockMvc.perform(
                rep.json(post("/api/v1/leads"), lead(rep, "Shed") + ",\"person\":{\"name\":\"Ben\"}}")));
        String valid = "{\"projectName\":\"Shed\",\"amount\":100,\"version\":0}";

        win(colleague, leadId, valid).andExpect(status().isNotFound());
        win(stranger, leadId, valid).andExpect(status().isNotFound());
        win(rep, leadId, "{\"projectName\":\"Shed\",\"amount\":100,\"version\":7}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        win(rep, leadId, "{\"projectName\":\" \",\"amount\":100,\"version\":0}").andExpect(status().isBadRequest());
        win(rep, leadId, "{\"projectName\":\"Shed\",\"amount\":-1,\"version\":0}")
                .andExpect(status().isBadRequest());
        win(rep, leadId, "{\"projectName\":\"Shed\",\"version\":0}").andExpect(status().isBadRequest());
        assertThat(count("select count(*) from projects where tenant_id = ?", tenant))
                .isZero();

        mockMvc.perform(rep.json(
                        put("/api/v1/leads/" + leadId + "/stage"),
                        "{\"stageId\":\"" + idByName(rep, "/api/v1/lifecycle-stages?kind=LEAD", "$", "Disqualified")
                                + "\",\"reason\":\"No budget\",\"version\":0}"))
                .andExpect(status().isOk());
        win(rep, leadId, "{\"projectName\":\"Shed\",\"amount\":100,\"version\":1}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_CLOSED"));
    }

    private ResultActions win(Session session, String leadId, String body) throws Exception {
        return mockMvc.perform(session.json(post("/api/v1/leads/" + leadId + "/win"), body));
    }

    private String lead(Session session, String name) throws Exception {
        return "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                + idByName(session, "/api/v1/enquiry-types?pageSize=100", "$.items", "Installation")
                + "\",\"sourceId\":\"" + idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", "Email")
                + "\",\"ownerId\":\"" + session.userId() + "\"";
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
