package nz.co.fernwork.crm.messaging;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import nz.co.fernwork.crm.TestSessions.Session;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Creates the customers, leads and quotes the messaging tests send from, through the API. */
public final class MessagingTestRecords {

    private final MockMvc mockMvc;

    public MessagingTestRecords(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    /** A customer owned by the session's member; email and phone may be null. */
    public String customer(Session session, String name, String email, String phone) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/customers"),
                "{\"name\":\"" + name + "\","
                        + (email == null ? "" : "\"email\":\"" + email + "\",")
                        + (phone == null ? "" : "\"phone\":\"" + phone + "\",")
                        + "\"sourceId\":\"" + idByName(session, "/api/v1/lead-sources?pageSize=100", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\"}")));
    }

    /** A lead of an existing customer, owned by the session's member. */
    public String lead(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                        + idByName(session, "/api/v1/enquiry-types?pageSize=100", "Installation")
                        + "\",\"sourceId\":\"" + idByName(session, "/api/v1/lead-sources?pageSize=100", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\",\"customerId\":\"" + customerId + "\"}")));
    }

    /** A quote of a lead, open to the lead's owner. */
    public String quote(Session session, String leadId) throws Exception {
        return createdId(
                mockMvc.perform(
                        session.json(
                                post("/api/v1/quotes"),
                                "{\"leadId\":\"" + leadId + "\",\"validUntil\":\""
                                        + LocalDate.now(ZoneId.of("Pacific/Auckland"))
                                                .plusDays(30)
                                        + "\",\"title\":\"Deck\",\"lines\":[{\"description\":\"Deck\",\"quantity\":1,\"unitPrice\":5000}]}")));
    }

    /** Wins the lead for the amount; the lead must be at the given version. */
    public ResultActions win(Session session, String leadId, String amount, int version) throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/leads/" + leadId + "/win"),
                "{\"projectName\":\"Deck build\",\"amount\":" + amount + ",\"version\":" + version + "}"));
    }

    public String idByName(Session session, String url, String name) throws Exception {
        String body = mockMvc.perform(session.as(get(url)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(body, "$.items[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }

    public static String createdId(ResultActions result) throws Exception {
        String body =
                result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }
}
