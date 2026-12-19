package nz.co.fernwork.crm.sales.lead;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class LeadComebackApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void aLeadIsReturnedOnlyWhenTheEarlierWonProjectsAreCompletedAndTheTenantShowsTheLabel() throws Exception {
        UUID tenant = testData.createTenant("Comeback Returned Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String first = leadWithPerson(rep, "Deck", "Aroha Smith", "aroha@example.com");
        String projectId = JsonPath.read(
                mockMvc.perform(rep.json(
                                post("/api/v1/leads/" + first + "/win"),
                                "{\"projectName\":\"Deck\",\"amount\":100,\"version\":0}"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.project.id");
        // The same person asks again: the customer is matched, not added
        String again = leadWithPerson(rep, "Fence", "Aroha Smith", "aroha@example.com");

        // Its project is still unfinished
        mockMvc.perform(rep.as(get("/api/v1/leads/" + again)))
                .andExpect(jsonPath("$.comeback").doesNotExist());

        mockMvc.perform(rep.json(
                        put("/api/v1/projects/" + projectId + "/stage"),
                        "{\"stageId\":\"" + stageId(rep, "Completed") + "\",\"version\":0}"))
                .andExpect(status().isOk());
        mockMvc.perform(rep.as(get("/api/v1/leads/" + again)))
                .andExpect(jsonPath("$.comeback").value("RETURNED"));
        // The won lead itself has no earlier lead
        mockMvc.perform(rep.as(get("/api/v1/leads/" + first)))
                .andExpect(jsonPath("$.comeback").doesNotExist());

        jdbcClient
                .sql("update tenant_settings set show_returned_label = false where tenant_id = ?")
                .param(tenant)
                .update();
        mockMvc.perform(rep.as(get("/api/v1/leads/" + again)))
                .andExpect(jsonPath("$.comeback").doesNotExist());
    }

    @Test
    void aLeadIsResurrectedWhenNoEarlierLeadWasWonButOneWasLost() throws Exception {
        UUID tenant = testData.createTenant("Comeback Resurrected Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String first = leadWithPerson(rep, "Deck", "Mere Walker", "mere@example.com");
        jdbcClient.sql("""
                        update leads set closed_at = now(), closed_reason = 'Too dear',
                            stage_id = (select id from lifecycle_stages where tenant_id = ? and kind = 'LEAD'
                                        and outcome = 'LOST')
                        where tenant_id = ? and id = ?
                        """).params(tenant, tenant, UUID.fromString(first)).update();
        String again = leadWithPerson(rep, "Deck again", "Mere Walker", "mere@example.com");

        mockMvc.perform(rep.as(get("/api/v1/leads/" + again)))
                .andExpect(jsonPath("$.comeback").value("RESURRECTED"));

        jdbcClient
                .sql("update tenant_settings set show_resurrected_label = false where tenant_id = ?")
                .param(tenant)
                .update();
        mockMvc.perform(rep.as(get("/api/v1/leads/" + again)))
                .andExpect(jsonPath("$.comeback").doesNotExist());
    }

    private String leadWithPerson(Session session, String name, String person, String email) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                        + idByName(session, "/api/v1/enquiry-types?pageSize=100", "$.items", "Installation")
                        + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\",\"person\":{\"name\":\"" + person
                        + "\",\"email\":\"" + email + "\"}}")));
    }

    private String stageId(Session session, String name) throws Exception {
        return idByName(session, "/api/v1/lifecycle-stages?kind=PROJECT", "$", name);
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
