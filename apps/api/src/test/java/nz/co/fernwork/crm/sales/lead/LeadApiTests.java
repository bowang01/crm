package nz.co.fernwork.crm.sales.lead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
class LeadApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void aLeadForANewPersonAddsTheCustomerWithTheLeadsOwner() throws Exception {
        UUID tenant = testData.createTenant("Lead New Person Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String body = create(
                        rep,
                        lead(rep, "Deck", "Phone enquiry")
                                + ",\"siteAddress\":\" 1 Queen St \",\"wantedDate\":\"2027-02-01\","
                                + "\"person\":{\"name\":\" Aroha Smith \",\"companyName\":\"Kauri Ltd\","
                                + "\"phone\":\"021 555 1234\",\"email\":\"aroha@example.co.nz\"}}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Deck"))
                .andExpect(jsonPath("$.personName").value("Aroha Smith"))
                .andExpect(jsonPath("$.companyName").value("Kauri Ltd"))
                .andExpect(jsonPath("$.siteAddress").value("1 Queen St"))
                .andExpect(jsonPath("$.wantedDate").value("2027-02-01"))
                .andExpect(jsonPath("$.stage.name").value("New"))
                .andExpect(jsonPath("$.stage.outcome").doesNotExist())
                .andExpect(jsonPath("$.hasQuote").value(false))
                .andExpect(jsonPath("$.enquiryType.name").value("Installation"))
                .andExpect(jsonPath("$.source.name").value("Phone enquiry"))
                .andExpect(jsonPath("$.privacyNoticeStatus").value("NOT_REQUIRED"))
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.customer.name").value("Aroha Smith"))
                .andExpect(jsonPath("$.customer.mayOpen").value(true))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String customerId = JsonPath.read(body, "$.customer.id");
        String id = JsonPath.read(body, "$.id");

        mockMvc.perform(rep.as(get("/api/v1/customers/" + customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.name").value("Prospect"))
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()))
                .andExpect(jsonPath("$.enquiryType.name").value("Installation"))
                .andExpect(jsonPath("$.source.name").value("Phone enquiry"));
        mockMvc.perform(rep.as(get("/api/v1/leads/" + id + "/stage-history")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].creation").value(true))
                .andExpect(jsonPath("$.items[0].toStage.name").value("New"))
                .andExpect(
                        jsonPath("$.items[0].changedBy.id").value(rep.userId().toString()));
    }

    @Test
    void creatingALeadRollsBackTheCustomerWhenTheFirstStageNeedsAQuote() throws Exception {
        UUID tenant = testData.createTenant("Lead First Stage Quote Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        jdbcClient
                .sql("update lifecycle_stages set needs_quote = true where tenant_id = ? and id = ?")
                .params(tenant, UUID.fromString(stageId(rep, "New")))
                .update();

        create(rep, lead(rep, "Deck", "Phone enquiry") + ",\"person\":{\"name\":\"Mere\"}}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_REQUIRED"));
        assertThat(jdbcClient
                        .sql("select count(*) from customers where tenant_id = ?")
                        .param(tenant)
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void aKnownPersonIsMatchedByEmailAlsoWhenAColleagueOwnsThem() throws Exception {
        UUID tenant = testData.createTenant("Lead Email Match Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String customerId = createdId(mockMvc.perform(admin.json(
                post("/api/v1/customers"),
                "{\"name\":\"Ben Jones\",\"email\":\"Ben@Example.com\",\"sourceId\":\"" + sourceId(admin, "Email")
                        + "\",\"ownerId\":\"" + colleague.userId() + "\"}")));

        mockMvc.perform(rep.as(get("/api/v1/customers/match?email=ben@example.COM")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.id").value(customerId))
                .andExpect(jsonPath("$.customer.name").value("Ben Jones"))
                .andExpect(jsonPath("$.customer.mayOpen").value(false));

        // As given on the lead; the customer keeps its name, gets the empty company and a pending notice
        create(
                        rep,
                        lead(rep, "Fence", "Referral")
                                + ",\"person\":{\"name\":\"Benjamin\",\"companyName\":\"Jones Ltd\","
                                + "\"email\":\"BEN@example.com\"}}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.personName").value("Benjamin"))
                .andExpect(jsonPath("$.customer.id").value(customerId))
                .andExpect(jsonPath("$.customer.name").value("Ben Jones"))
                .andExpect(jsonPath("$.customer.mayOpen").value(false))
                .andExpect(jsonPath("$.privacyNoticeStatus").value("PENDING"))
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()));
        mockMvc.perform(admin.as(get("/api/v1/customers/" + customerId)))
                .andExpect(jsonPath("$.name").value("Ben Jones"))
                .andExpect(jsonPath("$.companyName").value("Jones Ltd"))
                .andExpect(jsonPath("$.privacyNoticeStatus").value("PENDING"))
                .andExpect(jsonPath("$.owner.id").value(colleague.userId().toString()));
        assertThat(count("select count(*) from customers where tenant_id = ?", tenant))
                .isEqualTo(1);
    }

    @Test
    void anEnquiryOnlyCustomerMatchedByPhoneTakesTheLeadsOwner() throws Exception {
        UUID tenant = testData.createTenant("Lead Phone Match Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String customerId = createdId(mockMvc.perform(rep.json(
                post("/api/v1/customers"),
                "{\"name\":\"Walk in\",\"phone\":\"(09) 555-1234\",\"sourceId\":\"" + sourceId(rep, "Email") + "\"}")));

        create(
                        rep,
                        lead(rep, "Gate", "Email")
                                + ",\"person\":{\"name\":\"Mere\",\"phone\":\"09 555 1234\","
                                + "\"email\":\"mere@example.com\"}}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customer.id").value(customerId))
                .andExpect(jsonPath("$.email").value("mere@example.com"));
        mockMvc.perform(rep.as(get("/api/v1/customers/" + customerId)))
                .andExpect(jsonPath("$.enquiryOnly").value(false))
                .andExpect(jsonPath("$.stage.name").value("Prospect"))
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()))
                // A known customer keeps its details
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    @Test
    void aChosenCustomerMustBeInScopeAndGivesTheLeadItsDetails() throws Exception {
        UUID tenant = testData.createTenant("Lead Chosen Customer Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        String mine = createdId(mockMvc.perform(rep.json(
                post("/api/v1/customers"),
                "{\"name\":\"Tama\",\"phone\":\"021 111 2222\",\"sourceId\":\"" + sourceId(rep, "Email")
                        + "\",\"ownerId\":\"" + rep.userId() + "\"}")));
        String theirs = createdId(mockMvc.perform(colleague.json(
                post("/api/v1/customers"),
                "{\"name\":\"Hine\",\"sourceId\":\"" + sourceId(rep, "Email") + "\",\"ownerId\":\"" + colleague.userId()
                        + "\"}")));

        create(rep, lead(rep, "Roof", "Email") + ",\"customerId\":\"" + mine + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.personName").value("Tama"))
                .andExpect(jsonPath("$.phone").value("021 111 2222"));
        create(rep, lead(rep, "Roof", "Email") + ",\"customerId\":\"" + theirs + "\"}")
                .andExpect(status().isNotFound());
        create(rep, lead(rep, "Roof", "Email") + ",\"customerId\":\"" + mine + "\",\"person\":{\"name\":\"Both\"}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        create(rep, lead(rep, "Roof", "Email") + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void theOwnerMustBeWithinTheCreateReachAndMayBeOutsideTheScope() throws Exception {
        UUID tenant = testData.createTenant("Lead Owner Reach Ltd");
        jdbcClient
                .sql("update roles set create_scope = 'ALL' where tenant_id = ? and name = 'Manager'")
                .param(tenant)
                .update();
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session manager = testSessions.signInNewMember(tenant, "Manager");

        create(rep, lead(colleague, "Shed", "Email") + ",\"person\":{\"name\":\"Ana\"}}")
                .andExpect(status().isForbidden());
        // The manager has no team, so cannot open the lead, but the answer still shows it
        create(manager, lead(colleague, "Shed", "Email") + ",\"person\":{\"name\":\"Ana\"}}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.owner.id").value(colleague.userId().toString()));
    }

    @Test
    void stagesMoveOneStepNeedAQuoteAndCloseWithAReason() throws Exception {
        UUID tenant = testData.createTenant("Lead Stages Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String id = createdId(create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\"}}"));

        changeStage(rep, id, stageId(rep, "Quoted"), "", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        changeStage(rep, id, stageId(rep, "Contacted"), "", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.name").value("Contacted"))
                .andExpect(jsonPath("$.version").value(1));
        changeStage(rep, id, stageId(rep, "Quoted"), "", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_REQUIRED"));
        changeStage(rep, id, stageId(rep, "Lost"), ",\"reason\":\"Price\"", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_REQUIRED"));
        changeStage(rep, id, stageId(rep, "Won"), "", 1).andExpect(status().isConflict());
        changeStage(rep, id, stageId(rep, "Disqualified"), ",\"reason\":\" \"", 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        changeStage(rep, id, stageId(rep, "Contacted"), "", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        changeStage(rep, id, stageId(rep, "Disqualified"), ",\"reason\":\"Not our work\"", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.outcome").value("DISQUALIFIED"))
                .andExpect(jsonPath("$.closedReason").value("Not our work"))
                .andExpect(jsonPath("$.closedAt").exists());

        update(rep, id, "Bigger deck", 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_CLOSED"));
        mockMvc.perform(rep.as(get("/api/v1/leads/" + id + "/stage-history")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].toStage.name").value("Disqualified"))
                .andExpect(jsonPath("$.items[0].reason").value("Not our work"))
                .andExpect(jsonPath("$.items[0].correction").value(false));
    }

    @Test
    void anOpenLeadIsEditedAndKeepsTheGivenPerson() throws Exception {
        UUID tenant = testData.createTenant("Lead Edit Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String id = createdId(create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\"}}"));

        update(rep, id, " Bigger deck ", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Bigger deck"))
                .andExpect(jsonPath("$.personName").value("Ana"))
                .andExpect(jsonPath("$.expectedCloseDate").value("2027-03-01"))
                .andExpect(jsonPath("$.version").value(1));
        update(rep, id, "Again", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
    }

    @Test
    void onlyTheCorrectSwitchCorrectsAndItIsAudited() throws Exception {
        UUID tenant = testData.createTenant("Lead Correction Ltd");
        UUID team = testData.createTeam(tenant, "North");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session manager = testSessions.signInNewMember(tenant, "Manager", team);
        String id = createdId(create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\"}}"));
        changeStage(rep, id, stageId(rep, "Disqualified"), ",\"reason\":\"Mistake\"", 0)
                .andExpect(status().isOk());

        correct(rep, id, stageId(rep, "New"), "", 1).andExpect(status().isForbidden());
        correct(manager, id, stageId(rep, "Quoted"), "", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_REQUIRED"));
        correct(manager, id, stageId(rep, "Negotiation"), "", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.name").value("Negotiation"))
                .andExpect(jsonPath("$.closedAt").doesNotExist())
                .andExpect(jsonPath("$.closedReason").doesNotExist());

        mockMvc.perform(rep.as(get("/api/v1/leads/" + id + "/stage-history")))
                .andExpect(jsonPath("$.items[0].correction").value(true))
                .andExpect(jsonPath("$.items[0].fromStage.name").value("Disqualified"))
                .andExpect(jsonPath("$.items[0].changedBy.id")
                        .value(manager.userId().toString()));
        assertThat(count(
                        "select count(*) from audit_logs where tenant_id = ? and action = 'STAGE_CORRECTION'"
                                + " and entity_id = '" + id + "'",
                        tenant))
                .isEqualTo(1);
    }

    @Test
    void aClosedLeadOfADeletedCustomerIsNotReopened() throws Exception {
        UUID tenant = testData.createTenant("Lead Reopen Ltd");
        UUID team = testData.createTeam(tenant, "North");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session manager = testSessions.signInNewMember(tenant, "Manager", team);
        String id = createdId(create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\"}}"));
        changeStage(rep, id, stageId(rep, "Disqualified"), ",\"reason\":\"Mistake\"", 0)
                .andExpect(status().isOk());
        jdbcClient
                .sql("update customers set deleted_at = now() where tenant_id = ?")
                .param(tenant)
                .update();

        correct(manager, id, stageId(rep, "New"), "", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        mockMvc.perform(manager.as(get("/api/v1/leads/" + id)))
                .andExpect(jsonPath("$.stage.name").value("Disqualified"));
    }

    @Test
    void membersSeeLeadsInTheirScopeAndAnotherTenantNone() throws Exception {
        UUID tenant = testData.createTenant("Lead Scope Ltd");
        UUID other = testData.createTenant("Lead Scope Other Ltd");
        UUID team = testData.createTeam(tenant, "North");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session teammate = testSessions.signInNewMember(tenant, "Sales rep", team);
        Session manager = testSessions.signInNewMember(tenant, "Manager", team);
        Session stranger = testSessions.signInNewMember(other, "Admin");
        // Passed on by someone else, so its privacy notice is pending
        String id = createdId(create(
                rep,
                lead(rep, "Deck", "Referral")
                        + ",\"person\":{\"name\":\"Ana\",\"email\":\"ana@scope.example\",\"phone\":\"021 555 777\"}}"));

        mockMvc.perform(teammate.as(get("/api/v1/leads/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(teammate.json(post("/api/v1/leads/" + id + "/privacy-notified"), "{\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(teammate.as(get("/api/v1/leads")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(manager.as(get("/api/v1/leads/" + id))).andExpect(status().isOk());

        mockMvc.perform(stranger.as(get("/api/v1/leads/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(get("/api/v1/leads/" + id + "/stage-history")))
                .andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(get("/api/v1/leads")))
                .andExpect(jsonPath("$.total").value(0));
        update(stranger, id, "Taken", 0).andExpect(status().isNotFound());
        changeStage(stranger, id, stageId(rep, "Contacted"), "", 0).andExpect(status().isNotFound());
        correct(stranger, id, stageId(rep, "Contacted"), "", 0).andExpect(status().isNotFound());
        // Another tenant's customer cannot be chosen
        String customerId = JsonPath.read(
                mockMvc.perform(rep.as(get("/api/v1/leads/" + id)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.customer.id");
        create(stranger, lead(stranger, "Deck", "Email") + ",\"customerId\":\"" + customerId + "\"}")
                .andExpect(status().isNotFound());
        // The same person in another tenant is a stranger there
        mockMvc.perform(stranger.as(get("/api/v1/customers/match?email=ana@scope.example")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer").doesNotExist());
        mockMvc.perform(stranger.as(get("/api/v1/customers/match?phone=021555777")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer").doesNotExist());
        mockMvc.perform(rep.as(get("/api/v1/customers/match?phone=021-555-777")))
                .andExpect(jsonPath("$.customer.id").value(customerId));
        mockMvc.perform(stranger.json(post("/api/v1/leads/" + id + "/privacy-notified"), "{\"version\":0}"))
                .andExpect(status().isNotFound());
        handOverLead(stranger, id, stranger.userId(), 0).andExpect(status().isNotFound());
        mockMvc.perform(stranger.json(
                        post("/api/v1/customers/" + customerId + "/hand-over"),
                        "{\"toUserId\":\"" + stranger.userId() + "\",\"moveOpenLeads\":true,\"version\":0}"))
                .andExpect(status().isNotFound());
        assertThat(count("select count(*) from leads where tenant_id = ?", tenant))
                .isEqualTo(1);
        assertThat(count(
                        "select count(*) from leads where tenant_id = ? and version = 0"
                                + " and privacy_notice_status = 'PENDING' and owner_id = '" + rep.userId() + "'",
                        tenant))
                .isEqualTo(1);
        assertThat(count(
                        "select count(*) from customers where tenant_id = ? and version = 0"
                                + " and privacy_notice_status = 'PENDING'",
                        tenant))
                .isEqualTo(1);
    }

    @Test
    void theListIsFilteredAndTheBoardHasAColumnPerOpenStageAndWon() throws Exception {
        UUID tenant = testData.createTenant("Lead Board Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String deck = createdId(create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\"}}"));
        createdId(create(
                rep,
                lead(rep, "Fence", "Phone enquiry") + ",\"person\":{\"name\":\"Ben\",\"phone\":\"021 999 888\"}}"));
        String gate = createdId(create(rep, lead(rep, "Gate", "Email") + ",\"person\":{\"name\":\"Cy\"}}"));
        changeStage(rep, deck, stageId(rep, "Contacted"), "", 0).andExpect(status().isOk());
        changeStage(rep, gate, stageId(rep, "Disqualified"), ",\"reason\":\"No\"", 0)
                .andExpect(status().isOk());
        jdbcClient
                .sql("update leads set amount = 1500 where id = ?")
                .param(UUID.fromString(deck))
                .update();

        list(rep, "").andExpect(jsonPath("$.items[*].name").value(contains("Gate", "Fence", "Deck")));
        list(rep, "state=OPEN&sort=NAME&direction=ASC")
                .andExpect(jsonPath("$.items[*].name").value(contains("Deck", "Fence")));
        list(rep, "q=999888").andExpect(jsonPath("$.items[*].name").value(contains("Fence")));
        list(rep, "q=ana").andExpect(jsonPath("$.items[*].name").value(contains("Deck")));
        list(rep, "hasQuote=true").andExpect(jsonPath("$.items[*].name").value(contains("Deck")));
        list(rep, "sourceId=" + sourceId(rep, "Phone enquiry"))
                .andExpect(jsonPath("$.items[*].name").value(contains("Fence")));
        list(rep, "stageId=" + stageId(rep, "Contacted"))
                .andExpect(jsonPath("$.items[*].name").value(contains("Deck")));

        mockMvc.perform(rep.as(get("/api/v1/leads/board")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cardsPerColumn").value(50))
                .andExpect(jsonPath("$.columns[*].stage.name")
                        .value(contains("New", "Contacted", "Quoted", "Negotiation", "Won")))
                .andExpect(jsonPath("$.columns[0].count").value(1))
                .andExpect(jsonPath("$.columns[0].items[0].name").value("Fence"))
                .andExpect(jsonPath("$.columns[1].totalAmount").value(1500.0))
                .andExpect(jsonPath("$.columns[1].items[0].hasQuote").value(true))
                .andExpect(jsonPath("$.columns[4].count").value(0));
        mockMvc.perform(rep.as(get("/api/v1/leads/board?q=nothing")))
                .andExpect(jsonPath("$.columns[0].count").value(0))
                .andExpect(jsonPath("$.columns[1].count").value(0));
    }

    @Test
    void anOpenLeadIsHandedOverWithinTheReach() throws Exception {
        UUID tenant = testData.createTenant("Lead Hand Over Ltd");
        UUID other = testData.createTenant("Lead Hand Over Other Ltd");
        UUID north = testData.createTeam(tenant, "North");
        UUID south = testData.createTeam(tenant, "South");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", north);
        Session teammate = testSessions.signInNewMember(tenant, "Sales rep", north);
        Session southRep = testSessions.signInNewMember(tenant, "Sales rep", south);
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String id = createdId(create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\"}}"));

        handOverLead(rep, id, southRep.userId(), 0).andExpect(status().isForbidden());
        handOverLead(rep, id, rep.userId(), 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        handOverLead(stranger, id, stranger.userId(), 0).andExpect(status().isNotFound());
        handOverLead(rep, id, teammate.userId(), 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner.id").value(teammate.userId().toString()))
                .andExpect(jsonPath("$.team.id").value(north.toString()));
        mockMvc.perform(rep.as(get("/api/v1/leads/" + id))).andExpect(status().isNotFound());

        changeStage(teammate, id, stageId(rep, "Disqualified"), ",\"reason\":\"Spam\"", 1)
                .andExpect(status().isOk());
        handOverLead(teammate, id, rep.userId(), 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_CLOSED"));
    }

    @Test
    void handingOverACustomerCanTakeTheOldOwnersOpenLeadsAlong() throws Exception {
        UUID tenant = testData.createTenant("Lead Customer Hand Over Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        String open = createdId(create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\"}}"));
        String customerId = JsonPath.read(
                mockMvc.perform(rep.as(get("/api/v1/leads/" + open)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.customer.id");
        String closed = createdId(create(rep, lead(rep, "Fence", "Email") + ",\"customerId\":\"" + customerId + "\"}"));
        changeStage(rep, closed, stageId(rep, "Disqualified"), ",\"reason\":\"Spam\"", 0)
                .andExpect(status().isOk());

        // Without the option the leads stay where they are
        mockMvc.perform(admin.json(
                        post("/api/v1/customers/" + customerId + "/hand-over"),
                        "{\"toUserId\":\"" + colleague.userId() + "\",\"moveOpenLeads\":false,\"version\":0}"))
                .andExpect(status().isOk());
        mockMvc.perform(rep.as(get("/api/v1/leads/" + open)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0));
        mockMvc.perform(admin.json(
                        post("/api/v1/customers/" + customerId + "/hand-over"),
                        "{\"toUserId\":\"" + rep.userId() + "\",\"version\":1}"))
                .andExpect(status().isOk());

        mockMvc.perform(admin.json(
                        post("/api/v1/customers/" + customerId + "/hand-over"),
                        "{\"toUserId\":\"" + colleague.userId() + "\",\"moveOpenLeads\":true,\"version\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner.id").value(colleague.userId().toString()));

        mockMvc.perform(colleague.as(get("/api/v1/leads/" + open)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(rep.as(get("/api/v1/leads/" + open))).andExpect(status().isNotFound());
        // Closed leads stay with whoever had them
        mockMvc.perform(rep.as(get("/api/v1/leads/" + closed))).andExpect(status().isOk());
    }

    @Test
    void aLeadIsDeletedWithItsHistoryButAWonLeadStays() throws Exception {
        UUID tenant = testData.createTenant("Lead Delete Ltd");
        UUID other = testData.createTenant("Lead Delete Other Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        jdbcClient
                .sql("update roles set can_delete = false where tenant_id = ? and name = 'Manager'")
                .param(tenant)
                .update();
        Session manager = testSessions.signInNewMember(tenant, "Manager");
        String id = createdId(create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\"}}"));
        String won = createdId(create(rep, lead(rep, "Fence", "Email") + ",\"person\":{\"name\":\"Ben\"}}"));
        jdbcClient
                .sql("update leads set stage_id = ?, closed_at = now() where id = ?")
                .params(UUID.fromString(stageId(rep, "Won")), UUID.fromString(won))
                .update();

        mockMvc.perform(manager.as(delete("/api/v1/leads/" + id))).andExpect(status().isForbidden());
        mockMvc.perform(stranger.as(delete("/api/v1/leads/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(rep.as(delete("/api/v1/leads/" + won)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_WON"));
        mockMvc.perform(rep.as(delete("/api/v1/leads/" + id))).andExpect(status().isNoContent());

        mockMvc.perform(rep.as(get("/api/v1/leads/" + id))).andExpect(status().isNotFound());
        assertThat(count(
                        "select count(*) from lead_stage_history history join leads lead on lead.id = history.lead_id"
                                + " where history.tenant_id = ? and lead.id = '" + id + "'"
                                + " and history.deleted_at = lead.deleted_at",
                        tenant))
                .isEqualTo(1);
        assertThat(count(
                        "select count(*) from audit_logs where tenant_id = ? and action = 'DELETE'"
                                + " and entity_type = 'leads' and entity_id = '" + id + "'",
                        tenant))
                .isEqualTo(1);
    }

    @Test
    void tellingThePersonMarksTheCustomerAndAllItsPendingLeads() throws Exception {
        UUID tenant = testData.createTenant("Lead Privacy Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        String mine = createdId(create(
                rep, lead(rep, "Deck", "Referral") + ",\"person\":{\"name\":\"Ana\",\"email\":\"ana@example.com\"}}"));
        String theirs = createdId(create(
                colleague,
                lead(colleague, "Fence", "Referral")
                        + ",\"person\":{\"name\":\"Ana\",\"email\":\"ana@example.com\"}}"));
        String customerId = JsonPath.read(
                mockMvc.perform(rep.as(get("/api/v1/leads/" + mine)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.customer.id");

        mockMvc.perform(rep.json(post("/api/v1/leads/" + mine + "/privacy-notified"), "{\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.privacyNoticeStatus").value("NOTIFIED"))
                .andExpect(jsonPath("$.privacyNotifiedAt").exists());
        mockMvc.perform(colleague.as(get("/api/v1/leads/" + theirs)))
                .andExpect(jsonPath("$.privacyNoticeStatus").value("NOTIFIED"));
        assertThat(jdbcClient
                        .sql("select privacy_notice_status from customers where id = ?")
                        .param(UUID.fromString(customerId))
                        .query(String.class)
                        .single())
                .isEqualTo("NOTIFIED");
        mockMvc.perform(rep.json(post("/api/v1/leads/" + mine + "/privacy-notified"), "{\"version\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void requestsAreValidated() throws Exception {
        UUID tenant = testData.createTenant("Lead Validation Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        create(rep, "{\"name\":\" \",\"person\":{\"name\":\"\",\"email\":\"not-an-email\"}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\",\"phone\":\"call me\"}}")
                .andExpect(status().isBadRequest());
        String id = createdId(create(rep, lead(rep, "Deck", "Email") + ",\"person\":{\"name\":\"Ana\"}}"));
        changeStage(rep, id, UUID.randomUUID().toString(), "", 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(rep.as(get("/api/v1/leads?pageSize=101"))).andExpect(status().isBadRequest());
    }

    private String lead(Session session, String name, String source) throws Exception {
        return "{\"name\":\"" + name + "\",\"enquiryTypeId\":\"" + enquiryTypeId(session, "Installation")
                + "\",\"sourceId\":\"" + sourceId(session, source) + "\",\"ownerId\":\"" + session.userId() + "\"";
    }

    private ResultActions create(Session session, String body) throws Exception {
        return mockMvc.perform(session.json(post("/api/v1/leads"), body));
    }

    private ResultActions update(Session session, String id, String name, int version) throws Exception {
        return mockMvc.perform(session.json(
                put("/api/v1/leads/" + id),
                "{\"name\":\"" + name + "\",\"enquiryTypeId\":\"" + enquiryTypeId(session, "Repair")
                        + "\",\"expectedCloseDate\":\"2027-03-01\",\"version\":" + version + "}"));
    }

    private ResultActions changeStage(Session session, String id, String stageId, String extra, int version)
            throws Exception {
        return mockMvc.perform(session.json(
                put("/api/v1/leads/" + id + "/stage"),
                "{\"stageId\":\"" + stageId + "\"" + extra + ",\"version\":" + version + "}"));
    }

    private ResultActions correct(Session session, String id, String stageId, String extra, int version)
            throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/leads/" + id + "/stage-correction"),
                "{\"stageId\":\"" + stageId + "\"" + extra + ",\"version\":" + version + "}"));
    }

    private ResultActions handOverLead(Session session, String id, UUID toUserId, int version) throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/leads/" + id + "/hand-over"),
                "{\"toUserId\":\"" + toUserId + "\",\"version\":" + version + "}"));
    }

    private ResultActions list(Session session, String query) throws Exception {
        return mockMvc.perform(session.as(get("/api/v1/leads?" + query))).andExpect(status().isOk());
    }

    private long count(String sql, UUID tenant) {
        return jdbcClient.sql(sql).param(tenant).query(Long.class).single();
    }

    private static String createdId(ResultActions result) throws Exception {
        String body =
                result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String sourceId(Session session, String name) throws Exception {
        return idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", name);
    }

    private String enquiryTypeId(Session session, String name) throws Exception {
        return idByName(session, "/api/v1/enquiry-types?pageSize=100", "$.items", name);
    }

    private String stageId(Session session, String name) throws Exception {
        return idByName(session, "/api/v1/lifecycle-stages?kind=LEAD", "$", name);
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
