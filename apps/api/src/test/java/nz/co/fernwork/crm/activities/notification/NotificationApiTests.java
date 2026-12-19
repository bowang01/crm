package nz.co.fernwork.crm.activities.notification;

import static org.assertj.core.api.Assertions.assertThat;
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
class NotificationApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void theListHoldsOnlyTheCallersNotificationsNewestFirstWithTheRecordName() throws Exception {
        UUID tenant = testData.createTenant("Notification List Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Aroha Smith");

        note(admin, customerId, colleague.userId());
        note(admin, customerId, colleague.userId());
        UUID gone = UUID.randomUUID();
        insert(tenant, colleague.userId(), "TASK_DUE", "LEAD", gone);

        String json = mockMvc.perform(colleague.as(get("/api/v1/notifications")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andReturn()
                .getResponse()
                .getContentAsString();
        // Newest first; the record that cannot be found has no name, a customer shows its name
        assertThat((List<String>) JsonPath.read(json, "$.items[*].type"))
                .containsExactly("TASK_DUE", "MENTION", "MENTION");
        assertThat((String) JsonPath.read(json, "$.items[1].recordName")).isEqualTo("Aroha Smith");
        assertThat((String) JsonPath.read(json, "$.items[1].entityType")).isEqualTo("CUSTOMER");
        assertThat(json)
                .contains("\"entityId\":\"" + gone + "\"")
                .doesNotContain("\"entityId\":\"" + gone + "\",\"recordName\"");
        // The writer was told about nothing
        mockMvc.perform(admin.as(get("/api/v1/notifications")))
                .andExpect(jsonPath("$.total").value(0));
        // Paging
        mockMvc.perform(colleague.as(get("/api/v1/notifications?page=2&pageSize=2")))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(colleague.as(get("/api/v1/notifications?pageSize=101"))).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
    }

    @Test
    void markingOneReadKeepsTheOthersUnreadAndOnlyTheRecipientMayDoIt() throws Exception {
        UUID tenant = testData.createTenant("Notification Read Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Mere Walker");
        note(admin, customerId, colleague.userId());
        note(admin, customerId, colleague.userId());
        String json = mockMvc.perform(colleague.as(get("/api/v1/notifications")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String first = JsonPath.read(json, "$.items[0].id");

        // A colleague cannot read it away; the answer does not reveal it exists
        mockMvc.perform(admin.as(post("/api/v1/notifications/" + first + "/read")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(unread(colleague)).isEqualTo(2);

        mockMvc.perform(colleague.as(post("/api/v1/notifications/" + first + "/read")))
                .andExpect(status().isNoContent());
        // Reading again is fine
        mockMvc.perform(colleague.as(post("/api/v1/notifications/" + first + "/read")))
                .andExpect(status().isNoContent());
        assertThat(unread(colleague)).isEqualTo(1);
        mockMvc.perform(colleague.as(get("/api/v1/notifications?unreadOnly=true")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].read").value(false));
        mockMvc.perform(colleague.as(get("/api/v1/notifications")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[?(@.id == '" + first + "')].read").value(true));
        mockMvc.perform(colleague.as(post("/api/v1/notifications/" + UUID.randomUUID() + "/read")))
                .andExpect(status().isNotFound());
    }

    @Test
    void markingAllReadTouchesOnlyTheCallersNotificationsInTheirTenant() throws Exception {
        UUID tenant = testData.createTenant("Notification All Ltd");
        UUID other = testData.createTenant("Notification Other Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String customerId = customer(admin, "Kiri Tane");
        note(admin, customerId, colleague.userId());
        note(admin, customerId, colleague.userId());
        insert(other, stranger.userId(), "TASK_DUE", "TASK", UUID.randomUUID());
        insert(tenant, admin.userId(), "TASK_DUE", "TASK", UUID.randomUUID());

        mockMvc.perform(colleague.as(post("/api/v1/notifications/read-all"))).andExpect(status().isNoContent());

        assertThat(unread(colleague)).isZero();
        assertThat(unread(admin)).isEqualTo(1);
        assertThat(unread(stranger)).isEqualTo(1);
        // A second call changes nothing
        mockMvc.perform(colleague.as(post("/api/v1/notifications/read-all"))).andExpect(status().isNoContent());
        // The stranger cannot see the tenant's notifications, even by id
        String json = mockMvc.perform(admin.as(get("/api/v1/notifications")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String adminsOwn = JsonPath.read(json, "$.items[0].id");
        mockMvc.perform(stranger.as(post("/api/v1/notifications/" + adminsOwn + "/read")))
                .andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(get("/api/v1/notifications")))
                .andExpect(jsonPath("$.total").value(1));
    }

    private void insert(UUID tenant, UUID user, String type, String entityType, UUID entityId) {
        jdbcClient
                .sql("insert into notifications (id, tenant_id, user_id, type, entity_type, entity_id)"
                        + " values (?, ?, ?, ?, ?, ?)")
                .params(UUID.randomUUID(), tenant, user, type, entityType, entityId)
                .update();
    }

    private long unread(Session session) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/notifications/unread-count")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(json, "$.count")).longValue();
    }

    private void note(Session writer, String customerId, UUID mentioned) throws Exception {
        mockMvc.perform(writer.json(
                        post("/api/v1/activities"),
                        "{\"customerId\":\"" + customerId + "\",\"type\":\"NOTE\",\"content\":\"please look\","
                                + "\"mentionIds\":[\"" + mentioned + "\"]}"))
                .andExpect(status().isCreated());
    }

    private String customer(Session session, String name) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/lead-sources?pageSize=100")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(json, "$.items[?(@.name == 'Email')].id");
        String created = mockMvc.perform(session.json(
                        post("/api/v1/customers"),
                        "{\"name\":\"" + name + "\",\"sourceId\":\"" + ids.getFirst() + "\",\"ownerId\":\""
                                + session.userId() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(created, "$.id");
    }
}
