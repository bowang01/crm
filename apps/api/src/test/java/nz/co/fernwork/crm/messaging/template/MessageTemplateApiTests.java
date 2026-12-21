package nz.co.fernwork.crm.messaging.template;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.TestSessions;
import nz.co.fernwork.crm.TestSessions.Session;
import nz.co.fernwork.crm.messaging.MessagingTestRecords;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class MessageTemplateApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void anAdminAddsEditsAndDeletesTemplatesOfBothChannels() throws Exception {
        UUID tenant = testData.createTenant("Template Editor Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        mockMvc.perform(admin.json(
                        post("/api/v1/message-templates"),
                        "{\"channel\":\"EMAIL\",\"name\":\" Quote follow-up \",\"subject\":\" About your quote \","
                                + "\"body\":\" Kia ora {name} \"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channel").value("EMAIL"))
                .andExpect(jsonPath("$.name").value("Quote follow-up"))
                .andExpect(jsonPath("$.subject").value("About your quote"))
                .andExpect(jsonPath("$.body").value("Kia ora {name}"))
                .andExpect(jsonPath("$.version").value(0));
        String smsId = JsonPath.read(
                mockMvc.perform(admin.json(
                                post("/api/v1/message-templates"),
                                "{\"channel\":\"SMS\",\"name\":\"On my way\",\"body\":\"On my way, {me}\"}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.subject").doesNotExist())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.id");

        mockMvc.perform(admin.json(
                        put("/api/v1/message-templates/" + smsId),
                        "{\"name\":\"On the way\",\"body\":\"Nearly there\",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("On the way"))
                .andExpect(jsonPath("$.body").value("Nearly there"))
                .andExpect(jsonPath("$.channel").value("SMS"))
                .andExpect(jsonPath("$.version").value(1));
        // A stale version is refused
        mockMvc.perform(admin.json(
                        put("/api/v1/message-templates/" + smsId), "{\"name\":\"Late\",\"body\":\"x\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));

        mockMvc.perform(admin.as(get("/api/v1/message-templates")))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].name").value(contains("On the way", "Quote follow-up")));
        mockMvc.perform(admin.as(get("/api/v1/message-templates?channel=SMS")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("On the way"));
        mockMvc.perform(admin.as(get("/api/v1/message-templates?channel=EMAIL")))
                .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(admin.as(delete("/api/v1/message-templates/" + smsId))).andExpect(status().isNoContent());
        mockMvc.perform(admin.as(delete("/api/v1/message-templates/" + smsId))).andExpect(status().isNotFound());
        mockMvc.perform(admin.as(get("/api/v1/message-templates")))
                .andExpect(jsonPath("$.total").value(1));
        // Soft-deleted: the row stays
        org.assertj.core.api.Assertions.assertThat(jdbcClient
                        .sql("select count(*) from message_templates where tenant_id = ? and deleted_at is not null")
                        .param(tenant)
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void theListIsPagedAndSortedByNameIgnoringCase() throws Exception {
        UUID tenant = testData.createTenant("Template Paging Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        for (String name : new String[] {"bravo", "Alpha", "Charlie"}) {
            create(admin, "SMS", name, null).andExpect(status().isCreated());
        }

        mockMvc.perform(admin.as(get("/api/v1/message-templates?pageSize=2")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[*].name").value(contains("Alpha", "bravo")));
        mockMvc.perform(admin.as(get("/api/v1/message-templates?pageSize=2&page=2")))
                .andExpect(jsonPath("$.items[*].name").value(contains("Charlie")));
        mockMvc.perform(admin.as(get("/api/v1/message-templates?page=0"))).andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/message-templates?pageSize=101"))).andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/message-templates?channel=FAX"))).andExpect(status().isBadRequest());
    }

    @Test
    void everyMemberReadsButOnlyTheSettingsSwitchChanges() throws Exception {
        UUID tenant = testData.createTenant("Template Rights Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String id = createdId(create(admin, "SMS", "Reminder", null));

        mockMvc.perform(rep.as(get("/api/v1/message-templates")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));
        create(rep, "SMS", "Mine", null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(rep.json(
                        put("/api/v1/message-templates/" + id), "{\"name\":\"Hacked\",\"body\":\"x\",\"version\":0}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(rep.as(delete("/api/v1/message-templates/" + id))).andExpect(status().isForbidden());

        // The switch, not the role name, decides
        jdbcClient
                .sql("update roles set can_manage_settings = true where tenant_id = ? and name = 'Sales rep'")
                .param(tenant)
                .update();
        create(rep, "SMS", "Mine", null).andExpect(status().isCreated());
        // Nothing of the refused tries was saved
        mockMvc.perform(admin.as(get("/api/v1/message-templates")))
                .andExpect(jsonPath("$.items[*].name").value(contains("Mine", "Reminder")));
    }

    @Test
    void aSignedOutVisitorGetsNothing() throws Exception {
        mockMvc.perform(get("/api/v1/message-templates")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(
                        "/api/v1/message-templates/" + UUID.randomUUID() + "/filled?customerId=" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aNameIsUniquePerChannelIgnoringCaseAndFreeAgainAfterADelete() throws Exception {
        UUID tenant = testData.createTenant("Template Names Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String first = createdId(create(admin, "EMAIL", "Follow up", "Hello"));

        create(admin, "EMAIL", "  FOLLOW UP ", "Hello")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NAME_TAKEN"));
        // The other channel has its own names
        String sms = createdId(create(admin, "SMS", "follow up", null));
        // Renaming onto another template of the channel is refused; keeping or re-casing the own name is fine
        String second = createdId(create(admin, "EMAIL", "Thank you", "Hello"));
        mockMvc.perform(admin.json(
                        put("/api/v1/message-templates/" + second),
                        "{\"name\":\"follow UP\",\"subject\":\"S\",\"body\":\"x\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NAME_TAKEN"));
        mockMvc.perform(admin.json(
                        put("/api/v1/message-templates/" + second),
                        "{\"name\":\"THANK YOU\",\"subject\":\"S\",\"body\":\"x\",\"version\":0}"))
                .andExpect(status().isOk());
        mockMvc.perform(admin.json(
                        put("/api/v1/message-templates/" + sms),
                        "{\"name\":\"Follow up\",\"body\":\"x\",\"version\":0}"))
                .andExpect(status().isOk());

        mockMvc.perform(admin.as(delete("/api/v1/message-templates/" + first))).andExpect(status().isNoContent());
        create(admin, "EMAIL", "Follow up", "Hello").andExpect(status().isCreated());
    }

    @Test
    void invalidTemplatesAreRefused() throws Exception {
        UUID tenant = testData.createTenant("Template Invalid Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String email = createdId(create(admin, "EMAIL", "Valid email", "Hello"));
        String sms = createdId(create(admin, "SMS", "Valid sms", null));

        for (String bad : new String[] {
            // An email needs a subject, an SMS has none
            "{\"channel\":\"EMAIL\",\"name\":\"A\",\"body\":\"x\"}",
            "{\"channel\":\"SMS\",\"name\":\"A\",\"subject\":\"S\",\"body\":\"x\"}",
            // Missing or blank fields
            "{\"name\":\"A\",\"body\":\"x\"}",
            "{\"channel\":\"SMS\",\"body\":\"x\"}",
            "{\"channel\":\"SMS\",\"name\":\" \",\"body\":\"x\"}",
            "{\"channel\":\"SMS\",\"name\":\"A\",\"body\":\" \"}",
            "{\"channel\":\"EMAIL\",\"name\":\"A\",\"subject\":\" \",\"body\":\"x\"}",
            "{\"channel\":\"FAX\",\"name\":\"A\",\"body\":\"x\"}",
            // Too long
            "{\"channel\":\"SMS\",\"name\":\"" + "n".repeat(101) + "\",\"body\":\"x\"}",
            "{\"channel\":\"EMAIL\",\"name\":\"A\",\"subject\":\"" + "s".repeat(301) + "\",\"body\":\"x\"}",
            "{\"channel\":\"EMAIL\",\"name\":\"A\",\"subject\":\"S\",\"body\":\"" + "b".repeat(5001) + "\"}",
            "{\"channel\":\"SMS\",\"name\":\"A\",\"body\":\"" + "b".repeat(1001) + "\"}",
        }) {
            mockMvc.perform(admin.json(post("/api/v1/message-templates"), bad))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        // The longest allowed texts are fine
        create(admin, "EMAIL", "Max email", "b".repeat(5000)).andExpect(status().isCreated());
        create(admin, "SMS", "Max sms", "b".repeat(1000)).andExpect(status().isCreated());

        // The channel rules hold for changes too: an email keeps its subject, an SMS cannot gain one
        mockMvc.perform(admin.json(
                        put("/api/v1/message-templates/" + email),
                        "{\"name\":\"Valid email\",\"body\":\"x\",\"version\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(admin.json(
                        put("/api/v1/message-templates/" + sms),
                        "{\"name\":\"Valid sms\",\"subject\":\"S\",\"body\":\"x\",\"version\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(
                        put("/api/v1/message-templates/" + sms),
                        "{\"name\":\"Valid sms\",\"body\":\"" + "b".repeat(1001) + "\",\"version\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(put("/api/v1/message-templates/" + sms), "{\"name\":\"Valid sms\",\"body\":\"x\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(
                        put("/api/v1/message-templates/" + UUID.randomUUID()),
                        "{\"name\":\"A\",\"body\":\"x\",\"version\":0}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(admin.as(get("/api/v1/message-templates")))
                .andExpect(jsonPath("$.total").value(4));
    }

    @Test
    void aTemplateIsFilledForACustomerALeadAndAProject() throws Exception {
        UUID tenant = testData.createTenant("Template Fill Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Te Rangi", "aroha@example.co.nz", "021 555 1234");
        String leadId = records.lead(rep, "Kauri deck", customerId);
        records.win(rep, leadId, "4800", 0).andExpect(status().isOk());
        String projectId = jdbcClient
                .sql("select id from projects where tenant_id = ? and lead_id = ?")
                .params(tenant, UUID.fromString(leadId))
                .query(UUID.class)
                .single()
                .toString();
        String leadId2 = records.lead(rep, "Fence", customerId);
        String templateId = createdId(create(
                admin,
                "EMAIL",
                "Everything",
                "Kia ora {name}: {project} {amount} / {me} / {business} {unknown}",
                "Re {project}"));

        mockMvc.perform(rep.as(get("/api/v1/message-templates/" + templateId + "/filled?customerId=" + customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("Re "))
                .andExpect(jsonPath("$.body").value("Kia ora Aroha:   / Test User / Template Fill Ltd {unknown}"));
        mockMvc.perform(rep.as(get("/api/v1/message-templates/" + templateId + "/filled?projectId=" + projectId)))
                .andExpect(jsonPath("$.subject").value("Re Deck build"))
                .andExpect(jsonPath("$.body")
                        .value("Kia ora Aroha: Deck build $4,800.00 / Test User / Template Fill Ltd {unknown}"));
        mockMvc.perform(rep.as(get("/api/v1/message-templates/" + templateId + "/filled?leadId=" + leadId2)))
                .andExpect(jsonPath("$.subject").value("Re Fence"));

        // An SMS template has no subject to fill
        String sms = createdId(create(admin, "SMS", "Short", null, null).andExpect(status().isCreated()));
        mockMvc.perform(rep.as(get("/api/v1/message-templates/" + sms + "/filled?customerId=" + customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").doesNotExist())
                .andExpect(jsonPath("$.body").value("Hello Aroha"));
    }

    @Test
    void fillingNeedsExactlyOneRecordAndAccessToIt() throws Exception {
        UUID tenant = testData.createTenant("Template Fill Access Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", null, null);
        String leadId = records.lead(rep, "Deck", customerId);
        String templateId = createdId(create(admin, "SMS", "Hello", null, null));
        String base = "/api/v1/message-templates/" + templateId + "/filled";

        mockMvc.perform(rep.as(get(base)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(rep.as(get(base + "?customerId=" + customerId + "&leadId=" + leadId)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get(base + "?customerId=not-a-uuid"))).andExpect(status().isBadRequest());
        mockMvc.perform(rep.as(get(base + "?customerId=" + UUID.randomUUID()))).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(
                        get("/api/v1/message-templates/" + UUID.randomUUID() + "/filled?customerId=" + customerId)))
                .andExpect(status().isNotFound());
        // A colleague whose scope does not reach the record gets the same answer as for a missing one
        mockMvc.perform(colleague.as(get(base + "?customerId=" + customerId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(colleague.as(get(base + "?leadId=" + leadId))).andExpect(status().isNotFound());
        mockMvc.perform(admin.as(get(base + "?leadId=" + leadId))).andExpect(status().isOk());
    }

    @Test
    void tenantsNeverSeeEachOthersTemplates() throws Exception {
        UUID tenantA = testData.createTenant("Template Tenant A Ltd");
        UUID tenantB = testData.createTenant("Template Tenant B Ltd");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String templateA = createdId(create(adminA, "SMS", "Shared name", null, null));
        String customerA = records.customer(adminA, "Only A", null, null);
        String templateB = createdId(create(adminB, "SMS", "Shared name", null, null));
        String customerB = records.customer(adminB, "Only B", null, null);

        // The same name is free in another tenant
        mockMvc.perform(adminB.as(get("/api/v1/message-templates")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(templateB));
        mockMvc.perform(adminB.json(
                        put("/api/v1/message-templates/" + templateA),
                        "{\"name\":\"Stolen\",\"body\":\"x\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(delete("/api/v1/message-templates/" + templateA)))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(get("/api/v1/message-templates/" + templateA + "/filled?customerId=" + customerB)))
                .andExpect(status().isNotFound());
        // B's template cannot be filled with A's customer
        mockMvc.perform(adminB.as(get("/api/v1/message-templates/" + templateB + "/filled?customerId=" + customerA)))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminA.as(get("/api/v1/message-templates")))
                .andExpect(jsonPath("$.items[0].name").value("Shared name"))
                .andExpect(jsonPath("$.items[0].version").value(0));
    }

    private ResultActions create(Session session, String channel, String name, String body) throws Exception {
        return create(session, channel, name, body, channel.equals("EMAIL") ? "Subject" : null);
    }

    /** A template; the body defaults to a greeting, and an SMS has no subject. */
    private ResultActions create(Session session, String channel, String name, String body, String subject)
            throws Exception {
        String text = body == null ? "Hello {name}" : body;
        return mockMvc.perform(session.json(
                post("/api/v1/message-templates"),
                "{\"channel\":\"" + channel + "\",\"name\":\"" + name + "\","
                        + (subject == null ? "" : "\"subject\":\"" + subject + "\",")
                        + "\"body\":\"" + text + "\"}"));
    }

    private static String createdId(ResultActions result) throws Exception {
        return MessagingTestRecords.createdId(result);
    }
}
