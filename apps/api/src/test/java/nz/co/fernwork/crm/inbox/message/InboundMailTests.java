package nz.co.fernwork.crm.inbox.message;

import static nz.co.fernwork.crm.inbox.InboxTestMails.DOMAIN;
import static nz.co.fernwork.crm.inbox.InboxTestMails.SECRET;
import static nz.co.fernwork.crm.inbox.InboxTestMails.basic;
import static nz.co.fernwork.crm.inbox.InboxTestMails.deliver;
import static nz.co.fernwork.crm.inbox.InboxTestMails.mail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** The inbound mail webhook; secrets and the inbound domain come from application-test.yml. */
@IntegrationTest
class InboundMailTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void theWebhookMustProveItselfWithThePassword() throws Exception {
        UUID tenant = testData.createTenant("Inbound Auth Ltd");
        String key = inboxKey(admin(tenant));
        String json = mail(key, "x@example.com").json();

        deliver(mockMvc, null, json).andExpect(status().isForbidden());
        deliver(mockMvc, basic("wrong"), json).andExpect(status().isForbidden());
        deliver(mockMvc, basic(""), json).andExpect(status().isForbidden());
        deliver(mockMvc, "Bearer " + SECRET, json).andExpect(status().isForbidden());
        deliver(mockMvc, "Basic %%%not-base64", json).andExpect(status().isForbidden());
        assertThat(inboxRows(tenant)).isZero();

        deliver(mockMvc, basic(SECRET), json).andExpect(status().isOk());
        assertThat(inboxRows(tenant)).isEqualTo(1);
    }

    @Test
    void mailToTheInboxKeyWaitsUnsavedAndAPlusPartIsIgnored() throws Exception {
        UUID tenant = testData.createTenant("Inbound Key Ltd");
        String key = inboxKey(admin(tenant));

        deliver(
                        mockMvc,
                        mail(key.toUpperCase() + "+anything", "Sender@Example.com")
                                .name("Hemi Tane")
                                .subject("Quote please")
                                .text("  Can you quote a deck?  ")
                                .attachment("plan.pdf")
                                .date("Mon, 14 Dec 2026 10:00:00 +1300"))
                .andExpect(status().isOk());

        assertThat(inboxRows(tenant)).isEqualTo(1);
        var row = jdbcClient
                .sql("select from_email, from_name, subject, body, attachment_names::text, activity_id,"
                        + " received_at = '2026-12-13T21:00:00Z'::timestamptz from inbox_messages where tenant_id = ?")
                .param(tenant)
                .query((rs, n) -> new Object[] {
                    rs.getString(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getObject(6),
                    rs.getBoolean(7)
                })
                .single();
        assertThat(row[0]).isEqualTo("Sender@Example.com");
        assertThat(row[1]).isEqualTo("Hemi Tane");
        assertThat(row[2]).isEqualTo("Quote please");
        assertThat(row[3]).isEqualTo("Can you quote a deck?");
        assertThat((String) row[4]).contains("plan.pdf");
        assertThat(row[5]).isNull();
        assertThat(row[6]).isEqualTo(true);
    }

    @Test
    void theRecipientFallsBackToToFullAndMustBeInTheInboundDomain() throws Exception {
        UUID tenant = testData.createTenant("Inbound Domain Ltd");
        String key = inboxKey(admin(tenant));

        deliver(
                        mockMvc,
                        basic(SECRET),
                        "{\"ToFull\":[{\"Email\":\"" + key + "@" + DOMAIN + "\"}],\"From\":\"a@example.com\","
                                + "\"TextBody\":\"hi\",\"Headers\":[{\"Name\":\"Message-ID\",\"Value\":\"<tofull@x>\"}]}")
                .andExpect(status().isOk());
        assertThat(inboxRows(tenant)).isEqualTo(1);

        deliver(
                        mockMvc,
                        basic(SECRET),
                        "{\"OriginalRecipient\":\"" + key + "@other.example\",\"From\":\"a@example.com\","
                                + "\"TextBody\":\"hi\",\"Headers\":[{\"Name\":\"Message-ID\",\"Value\":\"<dom@x>\"}]}")
                .andExpect(status().isOk());
        deliver(mockMvc, basic(SECRET), "{\"From\":\"a@example.com\",\"TextBody\":\"hi\"}")
                .andExpect(status().isOk());
        assertThat(inboxRows(tenant)).isEqualTo(1);
    }

    @Test
    void unknownKeysAndUnwantedMailAreAcceptedAndDropped() throws Exception {
        UUID tenant = testData.createTenant("Inbound Drop Ltd");
        String key = inboxKey(admin(tenant));

        deliver(mockMvc, mail("0123456789abcdef0123456789abcdef", "a@example.com"))
                .andExpect(status().isOk());
        deliver(mockMvc, mail("reply+nosuchtoken", "a@example.com")).andExpect(status().isOk());
        deliver(mockMvc, mail(key, "a@example.com").header("X-Spam-Status", "Yes, score=9"))
                .andExpect(status().isOk());
        deliver(mockMvc, mail(key, "a@example.com").header("Auto-Submitted", "auto-replied"))
                .andExpect(status().isOk());
        deliver(mockMvc, mail(key, "a@example.com").header("Precedence", "bulk"))
                .andExpect(status().isOk());
        deliver(mockMvc, mail(key, "a@example.com").header("Precedence", "junk"))
                .andExpect(status().isOk());
        deliver(mockMvc, mail(key, "a@example.com").noSender()).andExpect(status().isOk());
        deliver(mockMvc, mail(key, "not an address")).andExpect(status().isOk());
        assertThat(inboxRows(tenant)).isZero();

        // Wanted headers do not drop a mail
        deliver(
                        mockMvc,
                        mail(key, "a@example.com")
                                .header("X-Spam-Status", "No, score=0")
                                .header("Auto-Submitted", "no")
                                .header("Precedence", "list-not-bulk"))
                .andExpect(status().isOk());
        assertThat(inboxRows(tenant)).isEqualTo(1);
    }

    @Test
    void aRepeatedMessageIdIsStoredOncePerTenantOnly() throws Exception {
        UUID tenantA = testData.createTenant("Inbound Dedupe A Ltd");
        UUID tenantB = testData.createTenant("Inbound Dedupe B Ltd");
        String keyA = inboxKey(admin(tenantA));
        String keyB = inboxKey(admin(tenantB));

        deliver(mockMvc, mail(keyA, "a@example.com").messageId("<same@mail>")).andExpect(status().isOk());
        deliver(mockMvc, mail(keyA, "a@example.com").messageId("<same@mail>")).andExpect(status().isOk());
        deliver(mockMvc, mail(keyB, "a@example.com").messageId("<same@mail>")).andExpect(status().isOk());

        assertThat(inboxRows(tenantA)).isEqualTo(1);
        assertThat(inboxRows(tenantB)).isEqualTo(1);
    }

    @Test
    void anHtmlOnlyBodyIsStrippedToTextAndALongBodyIsCut() throws Exception {
        UUID tenant = testData.createTenant("Inbound Html Ltd");
        String key = inboxKey(admin(tenant));

        deliver(
                        mockMvc,
                        mail(key, "a@example.com")
                                .html("<style>p{color:red}</style><p>Hello <b>there</b> &amp; welcome</p>"
                                        + "<script>alert(1)</script><div>Second</div>"))
                .andExpect(status().isOk());
        deliver(mockMvc, mail(key, "b@example.com").text("x".repeat(60_000))).andExpect(status().isOk());

        String html = body(tenant, "a@example.com");
        assertThat(html).contains("Hello there & welcome").contains("Second");
        assertThat(html).doesNotContain("<").doesNotContain("alert").doesNotContain("color");
        assertThat(body(tenant, "b@example.com")).hasSize(50_000);
    }

    @Test
    void aReplyIsFiledOnTheRecordAndTheSenderIsToldWithoutAnyoneSavingIt() throws Exception {
        UUID tenant = testData.createTenant("Inbound Reply Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", null);
        String leadId = records.lead(rep, "Deck", customerId);
        UUID sentId = sentMessage(rep, customerId, leadId);
        jdbcClient
                .sql("update sent_messages set reply_token = 'tok123abc' where id = ?")
                .param(sentId)
                .update();

        deliver(
                        mockMvc,
                        mail("reply+tok123abc", "aroha@example.co.nz")
                                .name("Aroha")
                                .subject("Re: Quote")
                                .text("Yes please")
                                .date("Mon, 14 Dec 2026 10:00:00 +1300"))
                .andExpect(status().isOk());

        var filed = jdbcClient
                .sql("select customer_id, lead_id, activity_id, saved_by_id, reply_to_sent_id, saved_at is not null"
                        + " from inbox_messages where tenant_id = ?")
                .param(tenant)
                .query((rs, n) -> new Object[] {
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class),
                    rs.getObject(4),
                    rs.getObject(5, UUID.class),
                    rs.getBoolean(6)
                })
                .single();
        assertThat(filed[0]).isEqualTo(UUID.fromString(customerId));
        assertThat(filed[1]).isEqualTo(UUID.fromString(leadId));
        assertThat(filed[2]).isNotNull();
        assertThat(filed[3]).isNull();
        assertThat(filed[4]).isEqualTo(sentId);
        assertThat(filed[5]).isEqualTo(true);
        var activity = jdbcClient
                .sql("select type, owner_id, content, lead_id from activities where tenant_id = ? and id = ?")
                .params(tenant, filed[2])
                .query((rs, n) -> new Object[] {
                    rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class)
                })
                .single();
        assertThat(activity[0]).isEqualTo("EMAIL");
        assertThat(activity[1]).isEqualTo(rep.userId());
        assertThat((String) activity[2]).contains("Re: Quote").contains("Yes please");
        assertThat(activity[3]).isEqualTo(UUID.fromString(leadId));
        assertThat(jdbcClient
                        .sql("select count(*) from notifications where tenant_id = ? and user_id = ?"
                                + " and type = 'REPLY_RECEIVED'")
                        .params(tenant, rep.userId())
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
        // The reply sits in the inbox already saved
        Session admin = admin(tenant);
        mockMvc.perform(admin.as(get("/api/v1/inbox")))
                .andExpect(jsonPath("$.items[0].savedTo.customerId").value(customerId));
    }

    @Test
    void aReplyToADeletedCustomerStaysUnfiledInTheInbox() throws Exception {
        UUID tenant = testData.createTenant("Inbound Gone Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Gone Person", "gone@example.co.nz", null);
        UUID sentId = sentMessage(rep, customerId, null);
        jdbcClient
                .sql("update sent_messages set reply_token = 'tokgone1' where id = ?")
                .param(sentId)
                .update();
        jdbcClient
                .sql("update customers set deleted_at = now() where id = ?")
                .param(UUID.fromString(customerId))
                .update();

        deliver(mockMvc, mail("reply+tokgone1", "aroha@example.co.nz")).andExpect(status().isOk());

        assertThat(inboxRows(tenant)).isEqualTo(1);
        assertThat(jdbcClient
                        .sql("select activity_id is null and customer_id is null from inbox_messages"
                                + " where tenant_id = ?")
                        .param(tenant)
                        .query(Boolean.class)
                        .single())
                .isTrue();
    }

    @Test
    void mailToAPlatformSourceBecomesAPoolEnquiryAndWithoutANameGoesToTheInbox() throws Exception {
        UUID tenant = testData.createTenant("Inbound Platform Ltd");
        Session admin = admin(tenant);
        String body = mockMvc.perform(admin.json(
                        post("/api/v1/lead-sources"),
                        "{\"name\":\"Builderscrack\",\"kind\":\"PLATFORM\",\"thirdParty\":true}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String mailKey = JsonPath.read(body, "$.intakeMailKey");
        String sourceId = JsonPath.read(body, "$.id");

        deliver(
                        mockMvc,
                        mail(mailKey, "noreply@platform.example")
                                .name("Mere Walker")
                                .replyTo("mere@example.co.nz")
                                .subject("New job: fence")
                                .text("Needs a fence built"))
                .andExpect(status().isOk());
        // Without a ReplyTo the sender's address is used
        deliver(mockMvc, mail(mailKey, "hemi@example.co.nz").name("Hemi").subject("Second"))
                .andExpect(status().isOk());
        assertThat(inboxRows(tenant)).isZero();

        mockMvc.perform(admin.as(get("/api/v1/pool?pageSize=100")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[?(@.name=='Mere Walker')].email").value("mere@example.co.nz"))
                .andExpect(jsonPath("$.items[?(@.name=='Mere Walker')].sourceDetail")
                        .value("New job: fence"))
                .andExpect(jsonPath("$.items[?(@.name=='Mere Walker')].message").value("Needs a fence built"))
                .andExpect(
                        jsonPath("$.items[?(@.name=='Mere Walker')].source.id").value(sourceId))
                .andExpect(jsonPath("$.items[?(@.name=='Hemi')].email").value("hemi@example.co.nz"));

        // No name: it cannot become an enquiry, so it waits in the inbox
        deliver(mockMvc, mail(mailKey, "anon@example.co.nz").subject("No name")).andExpect(status().isOk());
        assertThat(inboxRows(tenant)).isEqualTo(1);
        assertThat(jdbcClient
                        .sql("select count(*) from pool_enquiries where tenant_id = ?")
                        .param(tenant)
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
    }

    @Test
    void anInactiveSourceKeyAndAMailKeyOfAnotherTenantNeverLeak() throws Exception {
        UUID tenantA = testData.createTenant("Inbound Leak A Ltd");
        UUID tenantB = testData.createTenant("Inbound Leak B Ltd");
        Session adminA = admin(tenantA);
        String keyB = inboxKey(admin(tenantB));
        String body = mockMvc.perform(adminA.json(
                        post("/api/v1/lead-sources"),
                        "{\"name\":\"Platform A\",\"kind\":\"PLATFORM\",\"thirdParty\":true}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        jdbcClient
                .sql("update lead_sources set is_active = false where id = ?")
                .param(UUID.fromString(JsonPath.read(body, "$.id")))
                .update();

        deliver(
                        mockMvc,
                        mail(JsonPath.read(body, "$.intakeMailKey"), "a@example.com")
                                .name("A"))
                .andExpect(status().isOk());
        deliver(mockMvc, mail(keyB, "b@example.com")).andExpect(status().isOk());

        assertThat(inboxRows(tenantA)).isZero();
        assertThat(poolRows(tenantA)).isZero();
        assertThat(inboxRows(tenantB)).isEqualTo(1);
    }

    @Test
    void morethan120MailsAMinuteForOneBusinessAreRefusedWith429() throws Exception {
        UUID tenant = testData.createTenant("Inbound Rate Ltd");
        UUID other = testData.createTenant("Inbound Rate Other Ltd");
        String key = inboxKey(admin(tenant));
        String otherKey = inboxKey(admin(other));

        for (int i = 0; i < 120; i++) {
            deliver(mockMvc, mail(key, "a@example.com")).andExpect(status().isOk());
        }
        deliver(mockMvc, mail(key, "a@example.com")).andExpect(status().isTooManyRequests());
        // Another business is not affected
        deliver(mockMvc, mail(otherKey, "a@example.com")).andExpect(status().isOk());

        assertThat(inboxRows(tenant)).isEqualTo(120);
        assertThat(inboxRows(other)).isEqualTo(1);
    }

    @Test
    void aMailThatIsNotJsonIsABadRequest() throws Exception {
        deliver(mockMvc, basic(SECRET), "not json").andExpect(status().isBadRequest());
    }

    @Test
    void aReplyFromAnotherAddressIsNotFiledOnTheRecord() throws Exception {
        UUID tenant = testData.createTenant("Inbound Forward Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        MessagingTestRecords records = new MessagingTestRecords(mockMvc);
        String customerId = records.customer(rep, "Aroha Smith", "aroha@example.co.nz", null);
        UUID sentId = sentMessage(rep, customerId, null);
        jdbcClient
                .sql("update sent_messages set reply_token = 'tokfwd001' where id = ?")
                .param(sentId)
                .update();

        // The token travels with a forwarded mail: somebody else using it files nothing on the record
        deliver(mockMvc, mail("reply+tokfwd001", "someone.else@example.com")).andExpect(status().isOk());

        assertThat(inboxRows(tenant)).isEqualTo(1);
        assertThat(jdbcClient
                        .sql("select activity_id is null and reply_to_sent_id = ? from inbox_messages"
                                + " where tenant_id = ? and deleted_at is null")
                        .params(sentId, tenant)
                        .query(Boolean.class)
                        .single())
                .isTrue();
        assertThat(count("activities", tenant)).isEqualTo(1);
    }

    @Test
    void aRepeatedDeliveryOfPlatformMailMakesOnlyOneEnquiry() throws Exception {
        UUID tenant = testData.createTenant("Inbound Replay Ltd");
        Session admin = admin(tenant);
        String body = mockMvc.perform(admin.json(
                        post("/api/v1/lead-sources"),
                        "{\"name\":\"Builderscrack\",\"kind\":\"PLATFORM\",\"thirdParty\":true}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String mailKey = JsonPath.read(body, "$.intakeMailKey");

        for (int i = 0; i < 2; i++) {
            deliver(
                            mockMvc,
                            mail(mailKey, "noreply@platform.example")
                                    .name("Mere Walker")
                                    .messageId("<same@platform.example>"))
                    .andExpect(status().isOk());
        }

        assertThat(poolRows(tenant)).isEqualTo(1);
    }

    private UUID sentMessage(Session rep, String customerId, String leadId) throws Exception {
        String body = mockMvc.perform(rep.json(
                        post("/api/v1/messages/email"),
                        "{" + (leadId == null ? "\"customerId\":\"" + customerId : "\"leadId\":\"" + leadId) + "\","
                                + "\"to\":\"aroha@example.co.nz\",\"subject\":\"S\",\"body\":\"B\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private Session admin(UUID tenant) throws Exception {
        return testSessions.signInNewMember(tenant, "Admin");
    }

    private String inboxKey(Session admin) throws Exception {
        String body = mockMvc.perform(admin.as(get("/api/v1/settings/inbox-address")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.key");
    }

    /** The rows people can see; a deleted row only remembers a Message-ID. */
    private long inboxRows(UUID tenant) {
        return jdbcClient
                .sql("select count(*) from inbox_messages where tenant_id = ? and deleted_at is null")
                .param(tenant)
                .query(Long.class)
                .single();
    }

    private long poolRows(UUID tenant) {
        return count("pool_enquiries", tenant);
    }

    private long count(String table, UUID tenant) {
        return jdbcClient
                .sql("select count(*) from " + table + " where tenant_id = ?")
                .param(tenant)
                .query(Long.class)
                .single();
    }

    private String body(UUID tenant, String fromEmail) {
        return jdbcClient
                .sql("select body from inbox_messages where tenant_id = ? and from_email = ?")
                .params(tenant, fromEmail)
                .query(String.class)
                .single();
    }
}
