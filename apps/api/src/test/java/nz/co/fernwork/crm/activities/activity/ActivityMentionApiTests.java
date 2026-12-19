package nz.co.fernwork.crm.activities.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import nz.co.fernwork.crm.tenancy.member.MembershipStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class ActivityMentionApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void aNoteTellsEachMentionedColleagueOnceWithTheRecordTheNoteIsOn() throws Exception {
        UUID tenant = testData.createTenant("Mention Notes Ltd");
        UUID team = testData.createTeam(tenant, "Mention team");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session manager = testSessions.signInNewMember(tenant, "Manager", team);
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);

        // Duplicate ids are told once
        note(rep, "leadId", leadId, List.of(manager.userId(), admin.userId(), manager.userId()))
                .andExpect(status().isCreated());
        note(rep, "projectId", projectId, List.of(manager.userId())).andExpect(status().isCreated());
        note(rep, "customerId", customerId, List.of(admin.userId())).andExpect(status().isCreated());
        // No mention, and an empty list, tell nobody
        note(rep, "leadId", leadId, List.of()).andExpect(status().isCreated());
        mockMvc.perform(rep.json(
                        post("/api/v1/activities"),
                        "{\"leadId\":\"" + leadId + "\",\"type\":\"NOTE\",\"content\":\"plain\"}"))
                .andExpect(status().isCreated());

        assertThat(unread(manager)).isEqualTo(2);
        assertThat(unread(admin)).isEqualTo(2);
        assertThat(unread(rep)).isZero();
        assertThat(notifications(tenant, manager.userId(), "LEAD", leadId)).isEqualTo(1);
        assertThat(notifications(tenant, manager.userId(), "PROJECT", projectId))
                .isEqualTo(1);
        assertThat(notifications(tenant, admin.userId(), "LEAD", leadId)).isEqualTo(1);
        assertThat(notifications(tenant, admin.userId(), "CUSTOMER", customerId))
                .isEqualTo(1);
        assertThat(count("select count(*) from notifications where tenant_id = ? and type = 'MENTION'", tenant))
                .isEqualTo(4);
    }

    @Test
    void onlyANoteMayMentionAndOnlyColleaguesWhoMayOpenTheRecord() throws Exception {
        UUID tenant = testData.createTenant("Mention Rules Ltd");
        UUID other = testData.createTenant("Mention Other Ltd");
        UUID team = testData.createTeam(tenant, "Rules team");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session manager = testSessions.signInNewMember(tenant, "Manager", team);
        Session otherRep = testSessions.signInNewMember(tenant, "Sales rep");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        UUID inactive = testData.createUser(testData.uniqueEmail());
        testData.addMember(tenant, inactive, "Admin", MembershipStatus.INACTIVE);
        String customerId = customer(rep, "Mere Walker");
        String leadId = lead(rep, "Deck", customerId);

        // Other types
        for (String type : List.of("CALL", "VISIT", "EMAIL", "SMS")) {
            mention(rep, leadId, type, List.of(manager.userId()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        // Oneself, a colleague who cannot open the record, a nobody, an inactive member, another tenant
        for (UUID target : List.of(rep.userId(), otherRep.userId(), UUID.randomUUID(), inactive, stranger.userId())) {
            mention(rep, leadId, "NOTE", List.of(target))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        // One bad name refuses the whole note
        mention(rep, leadId, "NOTE", List.of(manager.userId(), otherRep.userId()))
                .andExpect(status().isBadRequest());
        // At most 20
        mention(rep, leadId, "NOTE", randomIds(21)).andExpect(status().isBadRequest());
        mention(rep, leadId, "NOTE", List.of(manager.userId(), manager.userId()))
                .andExpect(status().isCreated());
        // A null id in the list
        mockMvc.perform(rep.json(
                        post("/api/v1/activities"),
                        "{\"leadId\":\"" + leadId + "\",\"type\":\"NOTE\",\"content\":\"x\",\"mentionIds\":[null]}"))
                .andExpect(status().isBadRequest());

        // Nothing but the one good note was written, and only one person was told
        assertThat(count("select count(*) from activities where tenant_id = ?", tenant))
                .isEqualTo(1);
        assertThat(count("select count(*) from notifications where tenant_id = ?", tenant))
                .isEqualTo(1);
        assertThat(count("select count(*) from notifications where user_id in (?)", otherRep.userId()))
                .isZero();
    }

    @Test
    void exactly20MentionsAreAccepted() throws Exception {
        UUID tenant = testData.createTenant("Mention Limit Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = customer(admin, "Kiri Tane");
        List<UUID> ids = IntStream.range(0, 20)
                .mapToObj(i -> {
                    UUID id = testData.createUser(testData.uniqueEmail());
                    testData.addMember(tenant, id, "Admin");
                    return id;
                })
                .toList();

        note(admin, "customerId", customerId, ids).andExpect(status().isCreated());

        assertThat(count("select count(*) from notifications where tenant_id = ?", tenant))
                .isEqualTo(20);
    }

    @Test
    void theUnreadCountIsTheCallersOwnAndNoOtherTenantsOrColleagues() throws Exception {
        UUID tenant = testData.createTenant("Unread Tenant A Ltd");
        UUID other = testData.createTenant("Unread Tenant B Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session colleague = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String customerId = customer(admin, "Hana Reid");

        assertThat(unread(colleague)).isZero();
        note(admin, "customerId", customerId, List.of(colleague.userId())).andExpect(status().isCreated());
        note(admin, "customerId", customerId, List.of(colleague.userId())).andExpect(status().isCreated());

        assertThat(unread(colleague)).isEqualTo(2);
        assertThat(unread(admin)).isZero();
        assertThat(unread(stranger)).isZero();
        // A read notification is not counted
        jdbcClient
                .sql("update notifications set read_at = now() where tenant_id = ? and id = ("
                        + "select id from notifications where tenant_id = ? order by id limit 1)")
                .params(tenant, tenant)
                .update();
        assertThat(unread(colleague)).isEqualTo(1);
        // Not signed in
        mockMvc.perform(get("/api/v1/notifications/unread-count")).andExpect(status().isUnauthorized());
    }

    @Test
    void mentionableListsActiveColleaguesWhoMayOpenTheRecordButNotTheCaller() throws Exception {
        UUID tenant = testData.createTenant("Mentionable Ltd");
        UUID team = testData.createTeam(tenant, "Mentionable team");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session manager = testSessions.signInNewMember(tenant, "Manager", team);
        Session otherRep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        UUID inactive = testData.createUser(testData.uniqueEmail());
        testData.addMember(tenant, inactive, "Admin", MembershipStatus.INACTIVE);
        String customerId = customer(rep, "Aroha Smith");
        String leadId = lead(rep, "Deck", customerId);
        String projectId = project(rep, "Fence", customerId);

        for (String[] record :
                List.of(new String[] {"leadId", leadId}, new String[] {"projectId", projectId}, new String[] {
                    "customerId", customerId
                })) {
            String json = mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?" + record[0] + "=" + record[1])))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(2))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            List<String> ids = JsonPath.read(json, "$.items[*].id");
            assertThat(ids)
                    .containsExactlyInAnyOrder(
                            manager.userId().toString(), admin.userId().toString());
        }
        // The admin sees the rep and the manager, not themselves
        mockMvc.perform(admin.as(get("/api/v1/activities/mentionable?leadId=" + leadId)))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(
                        jsonPath("$.items[?(@.id == '" + rep.userId() + "')]").isNotEmpty())
                .andExpect(
                        jsonPath("$.items[?(@.id == '" + admin.userId() + "')]").isEmpty());
        // Paging
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?leadId=" + leadId + "&page=2&pageSize=1")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1));
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?leadId=" + leadId + "&page=3&pageSize=1")))
                .andExpect(jsonPath("$.items.length()").value(0));
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?leadId=" + leadId + "&page=0")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?leadId=" + leadId + "&pageSize=101")))
                .andExpect(status().isBadRequest());
        // q filters by name; every test user is called Test User
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?leadId=" + leadId + "&q=zzz-nobody")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?leadId=" + leadId + "&q=Test")))
                .andExpect(jsonPath("$.total").value(2));
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?leadId=" + leadId + "&q=" + "x".repeat(101))))
                .andExpect(status().isBadRequest());
        // A caller who cannot open the record gets NOT_FOUND
        mockMvc.perform(otherRep.as(get("/api/v1/activities/mentionable?leadId=" + leadId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(otherRep.as(get("/api/v1/activities/mentionable?customerId=" + customerId)))
                .andExpect(status().isNotFound());
        mockMvc.perform(otherRep.as(get("/api/v1/activities/mentionable?projectId=" + projectId)))
                .andExpect(status().isNotFound());
        // Exactly one record id, and a record that does not exist
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?leadId=" + leadId + "&customerId=" + customerId)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get("/api/v1/activities/mentionable?leadId=" + UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    @Test
    void otherTenantsCannotListMentionableColleagues() throws Exception {
        UUID tenant = testData.createTenant("Mentionable Tenant A Ltd");
        UUID other = testData.createTenant("Mentionable Tenant B Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String customerId = customer(admin, "Ben Cooper");
        String leadId = lead(admin, "Deck", customerId);

        mockMvc.perform(stranger.as(get("/api/v1/activities/mentionable?leadId=" + leadId)))
                .andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(get("/api/v1/activities/mentionable?customerId=" + customerId)))
                .andExpect(status().isNotFound());
        // The stranger's own colleagues never include members of another tenant
        mockMvc.perform(stranger.as(
                        get("/api/v1/activities/mentionable?customerId=" + customer(stranger, "Own customer"))))
                .andExpect(jsonPath("$.total").value(0));
    }

    private static List<UUID> randomIds(int count) {
        return IntStream.range(0, count).mapToObj(i -> UUID.randomUUID()).toList();
    }

    private long unread(Session session) throws Exception {
        String json = mockMvc.perform(session.as(get("/api/v1/notifications/unread-count")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(json, "$.count")).longValue();
    }

    private long notifications(UUID tenant, UUID user, String entityType, String entityId) {
        return jdbcClient
                .sql("select count(*) from notifications where tenant_id = ? and user_id = ? and type = 'MENTION'"
                        + " and entity_type = ? and entity_id = ?")
                .params(tenant, user, entityType, UUID.fromString(entityId))
                .query(Long.class)
                .single();
    }

    private long count(String sql, UUID param) {
        return jdbcClient.sql(sql).param(param).query(Long.class).single();
    }

    private ResultActions note(Session session, String recordKey, String recordId, List<UUID> mentions)
            throws Exception {
        return send(session, recordKey, recordId, "NOTE", mentions);
    }

    private ResultActions mention(Session session, String leadId, String type, List<UUID> mentions) throws Exception {
        return send(session, "leadId", leadId, type, mentions);
    }

    private ResultActions send(Session session, String recordKey, String recordId, String type, List<UUID> mentions)
            throws Exception {
        String ids = mentions.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(",", "[", "]"));
        return mockMvc.perform(session.json(
                post("/api/v1/activities"),
                "{\"" + recordKey + "\":\"" + recordId + "\",\"type\":\"" + type
                        + "\",\"content\":\"@colleague please look\",\"mentionIds\":" + ids + "}"));
    }

    private String customer(Session session, String name) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/customers"),
                "{\"name\":\"" + name + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\"}")));
    }

    private String lead(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/leads"),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\""
                        + idByName(session, "/api/v1/enquiry-types?pageSize=100", "Installation")
                        + "\",\"sourceId\":\""
                        + idByName(session, "/api/v1/lead-sources?pageSize=100", "Email")
                        + "\",\"ownerId\":\"" + session.userId() + "\",\"customerId\":\"" + customerId + "\"}")));
    }

    private String project(Session session, String name, String customerId) throws Exception {
        return createdId(mockMvc.perform(session.json(
                post("/api/v1/projects"), "{\"customerId\":\"" + customerId + "\",\"name\":\"" + name + "\"}")));
    }

    private static String createdId(ResultActions result) throws Exception {
        String json =
                result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private String idByName(Session session, String url, String name) throws Exception {
        String json = mockMvc.perform(session.as(get(url)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> ids = JsonPath.read(json, "$.items[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }
}
