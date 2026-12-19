package nz.co.fernwork.crm.sales.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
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
class CustomerApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void aCustomerWithAnOwnerGetsTheNewCustomerStatus() throws Exception {
        UUID tenant = testData.createTenant("Customer Owner Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String phone = sourceId(admin, "Phone enquiry");
        String installation = enquiryTypeId(admin, "Installation");

        String id = create(
                        admin,
                        "{\"name\":\" Aroha Smith \",\"companyName\":\" \",\"phone\":\"021 555 1234\","
                                + "\"email\":\"Aroha@Example.co.nz\",\"city\":\"Auckland\",\"enquiryTypeId\":\""
                                + installation + "\",\"sourceId\":\"" + phone + "\",\"sourceDetail\":\"Called in\","
                                + "\"ownerId\":\"" + admin.userId() + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Aroha Smith"))
                .andExpect(jsonPath("$.companyName").doesNotExist())
                .andExpect(jsonPath("$.enquiryOnly").value(false))
                .andExpect(jsonPath("$.stage.name").value("Prospect"))
                .andExpect(jsonPath("$.owner.id").value(admin.userId().toString()))
                .andExpect(jsonPath("$.source.name").value("Phone enquiry"))
                .andExpect(jsonPath("$.sourceDetail").value("Called in"))
                .andExpect(jsonPath("$.enquiryType.name").value("Installation"))
                .andExpect(jsonPath("$.privacyNoticeStatus").value("NOT_REQUIRED"))
                .andExpect(jsonPath("$.countryCode").value("NZ"))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String customerId = JsonPath.read(id, "$.id");

        mockMvc.perform(admin.as(get("/api/v1/customers/" + customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("Aroha@Example.co.nz"));
        mockMvc.perform(admin.as(get("/api/v1/customers")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].stage.name").value("Prospect"))
                .andExpect(jsonPath("$.items[0].owner.id").value(admin.userId().toString()));
    }

    @Test
    void aThirdPartySourceNeedsAPrivacyNoticeUntilThePersonIsTold() throws Exception {
        UUID tenant = testData.createTenant("Customer Privacy Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");

        String body = create(rep, "{\"name\":\"Ben Jones\",\"sourceId\":\"" + sourceId(rep, "Referral") + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.enquiryOnly").value(true))
                .andExpect(jsonPath("$.stage").doesNotExist())
                .andExpect(jsonPath("$.owner").doesNotExist())
                .andExpect(jsonPath("$.source.thirdParty").value(true))
                .andExpect(jsonPath("$.privacyNoticeStatus").value("PENDING"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = JsonPath.read(body, "$.id");

        mockMvc.perform(rep.json(post("/api/v1/customers/" + id + "/privacy-notified"), "{\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.privacyNoticeStatus").value("NOTIFIED"))
                .andExpect(jsonPath("$.privacyNotifiedAt").exists())
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(rep.json(post("/api/v1/customers/" + id + "/privacy-notified"), "{\"version\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void membersSeeOnlyCustomersInTheirScopeAndEveryEnquiryOnlyCustomer() throws Exception {
        UUID tenant = testData.createTenant("Customer Scope Ltd");
        UUID north = testData.createTeam(tenant, "North");
        UUID south = testData.createTeam(tenant, "South");
        Session repNorth = testSessions.signInNewMember(tenant, "Sales rep", north);
        Session otherRepNorth = testSessions.signInNewMember(tenant, "Sales rep", north);
        Session repSouth = testSessions.signInNewMember(tenant, "Sales rep", south);
        Session managerNorth = testSessions.signInNewMember(tenant, "Manager", north);
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String source = sourceId(admin, "Email");

        String own = createdId(create(repNorth, owned("North own", source, repNorth.userId())));
        createdId(create(repSouth, owned("South own", source, repSouth.userId())));
        createdId(create(repSouth, "{\"name\":\"Open enquiry\",\"sourceId\":\"" + source + "\"}"));

        assertNames(repNorth, "North own", "Open enquiry");
        assertNames(otherRepNorth, "Open enquiry");
        assertNames(managerNorth, "North own", "Open enquiry");
        assertNames(admin, "North own", "Open enquiry", "South own");

        mockMvc.perform(otherRepNorth.as(get("/api/v1/customers/" + own)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(otherRepNorth.json(put("/api/v1/customers/" + own), "{\"name\":\"Taken over\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(otherRepNorth.json(
                        put("/api/v1/customers/" + own + "/stage"),
                        "{\"stageId\":\"" + stageId(admin, "CUSTOMER", "Active") + "\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(otherRepNorth.json(post("/api/v1/customers/" + own + "/privacy-notified"), "{\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(managerNorth.json(
                        put("/api/v1/customers/" + own), "{\"name\":\"North renamed\",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("North renamed"))
                .andExpect(jsonPath("$.team.name").value("North"));
    }

    @Test
    void aTeamScopeWithoutATeamSeesOnlyOwnCustomers() throws Exception {
        UUID tenant = testData.createTenant("Customer No Team Ltd");
        Session managerWithoutTeam = testSessions.signInNewMember(tenant, "Manager");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        String source = sourceId(rep, "Email");
        createdId(create(managerWithoutTeam, owned("Manager own", source, managerWithoutTeam.userId())));
        createdId(create(rep, owned("Rep own", source, rep.userId())));
        createdId(create(rep, "{\"name\":\"Open enquiry\",\"sourceId\":\"" + source + "\"}"));

        assertNames(managerWithoutTeam, "Manager own", "Open enquiry");
    }

    @Test
    void aRoleMayCreateForColleaguesItCannotSee() throws Exception {
        UUID tenant = testData.createTenant("Customer Wide Create Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        jdbcClient
                .sql("update roles set create_scope = 'ALL' where tenant_id = ? and name = 'Sales rep'")
                .param(tenant)
                .update();
        String source = sourceId(rep, "Email");

        String id = createdId(create(rep, owned("For a colleague", source, colleague.userId()))
                .andExpect(jsonPath("$.owner.id").value(colleague.userId().toString())));

        mockMvc.perform(rep.as(get("/api/v1/customers/" + id))).andExpect(status().isNotFound());
        assertNames(rep);
        assertNames(colleague, "For a colleague");
    }

    @Test
    void anotherTenantCannotReadOrChangeACustomer() throws Exception {
        UUID tenantA = testData.createTenant("Customer Tenant A");
        UUID tenantB = testData.createTenant("Customer Tenant B");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        Session adminB = testSessions.signInNewMember(tenantB, "Admin");
        String id = createdId(create(
                adminA,
                "{\"name\":\"Only in A\",\"email\":\"shared@example.com\",\"sourceId\":\"" + sourceId(adminA, "Email")
                        + "\"}"));

        mockMvc.perform(adminB.as(get("/api/v1/customers/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(adminB.json(put("/api/v1/customers/" + id), "{\"name\":\"Changed by B\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.json(post("/api/v1/customers/" + id + "/privacy-notified"), "{\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(adminB.as(get("/api/v1/customers")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        // The email is unique per tenant, not across tenants
        create(
                        adminB,
                        "{\"name\":\"Same email in B\",\"email\":\"SHARED@example.com\",\"sourceId\":\""
                                + sourceId(adminB, "Email") + "\"}")
                .andExpect(status().isCreated());
        // A source of tenant A cannot be used in tenant B
        create(adminB, "{\"name\":\"Wrong source\",\"sourceId\":\"" + sourceId(adminA, "Email") + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void anEmailIsUsedByOneCustomerOnlyAlsoOutsideTheScope() throws Exception {
        UUID tenant = testData.createTenant("Customer Email Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session otherRep = testSessions.signInNewMember(tenant, "Sales rep");
        String source = sourceId(rep, "Email");
        create(
                        rep,
                        "{\"name\":\"First\",\"email\":\"kim@example.com\",\"sourceId\":\"" + source
                                + "\",\"ownerId\":\"" + rep.userId() + "\"}")
                .andExpect(status().isCreated());

        create(otherRep, "{\"name\":\"Second\",\"email\":\"KIM@example.com\",\"sourceId\":\"" + source + "\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
        String other = createdId(create(otherRep, "{\"name\":\"Second\",\"sourceId\":\"" + source + "\"}"));
        mockMvc.perform(otherRep.json(
                        put("/api/v1/customers/" + other),
                        "{\"name\":\"Second\",\"email\":\"Kim@Example.com\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
    }

    @Test
    void theOwnerMustBeWithinTheCreateReachOfTheRole() throws Exception {
        UUID tenant = testData.createTenant("Customer Reach Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String source = sourceId(rep, "Email");

        create(rep, owned("For a colleague", source, colleague.userId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        create(rep, owned("For nobody", source, UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        create(admin, owned("Given to a rep", source, colleague.userId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.owner.id").value(colleague.userId().toString()));
        assertNames(colleague, "Given to a rep");
    }

    @Test
    void requestsAreValidated() throws Exception {
        UUID tenant = testData.createTenant("Customer Validation Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String source = sourceId(admin, "Email");

        create(admin, "{\"name\":\" \",\"sourceId\":\"" + source + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        create(admin, "{\"name\":\"No source\"}").andExpect(status().isBadRequest());
        create(admin, "{\"name\":\"Bad email\",\"email\":\"not-an-email\",\"sourceId\":\"" + source + "\"}")
                .andExpect(status().isBadRequest());
        create(admin, "{\"name\":\"Bad postcode\",\"postcode\":\"60110\",\"sourceId\":\"" + source + "\"}")
                .andExpect(status().isBadRequest());
        create(admin, "{\"name\":\"Bad phone\",\"phone\":\"call me\",\"sourceId\":\"" + source + "\"}")
                .andExpect(status().isBadRequest());

        // A hidden source or enquiry type cannot be chosen
        String sourceRow = mockMvc.perform(admin.json(
                        put("/api/v1/lead-sources/" + source),
                        "{\"name\":\"Email\",\"thirdParty\":false,\"active\":false,\"version\":0}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        create(admin, "{\"name\":\"Hidden source\",\"sourceId\":\"" + JsonPath.read(sourceRow, "$.id") + "\"}")
                .andExpect(status().isBadRequest());
        create(
                        admin,
                        "{\"name\":\"Unknown type\",\"enquiryTypeId\":\"" + UUID.randomUUID() + "\",\"sourceId\":\""
                                + sourceId(admin, "Event") + "\"}")
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/customers?pageSize=101"))).andExpect(status().isBadRequest());
        mockMvc.perform(admin.as(get("/api/v1/customers?sort=OWNER"))).andExpect(status().isBadRequest());
    }

    @Test
    void theStatusIsChangedByHandOnlyForCustomersWithAnOwner() throws Exception {
        UUID tenant = testData.createTenant("Customer Status Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String source = sourceId(admin, "Email");
        String active = stageId(admin, "CUSTOMER", "Active");
        String owned = createdId(create(admin, owned("Owned", source, admin.userId())));
        String enquiry = createdId(create(admin, "{\"name\":\"Enquiry\",\"sourceId\":\"" + source + "\"}"));

        mockMvc.perform(admin.json(
                        put("/api/v1/customers/" + owned + "/stage"), "{\"stageId\":\"" + active + "\",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage.name").value("Active"))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(admin.json(
                        put("/api/v1/customers/" + owned + "/stage"), "{\"stageId\":\"" + active + "\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));
        mockMvc.perform(admin.json(
                        put("/api/v1/customers/" + owned + "/stage"),
                        "{\"stageId\":\"" + stageId(admin, "LEAD", "New") + "\",\"version\":1}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(admin.json(
                        put("/api/v1/customers/" + enquiry + "/stage"),
                        "{\"stageId\":\"" + active + "\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        // A status in use cannot be deleted from the settings
        mockMvc.perform(admin.as(get("/api/v1/lifecycle-stages?kind=CUSTOMER")))
                .andExpect(jsonPath("$[?(@.name == 'Active')].inUse").value(contains(true)));
    }

    @Test
    void theListIsSearchedFilteredAndSorted() throws Exception {
        UUID tenant = testData.createTenant("Customer Search Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String email = sourceId(admin, "Email");
        String event = sourceId(admin, "Event");
        create(
                        admin,
                        "{\"name\":\"Cara Lee\",\"companyName\":\"Lee Builders\",\"phone\":\"(09) 123-4567\","
                                + "\"sourceId\":\"" + email + "\",\"ownerId\":\"" + admin.userId() + "\"}")
                .andExpect(status().isCreated());
        create(admin, "{\"name\":\"adam Ng\",\"email\":\"adam_ng@example.com\",\"sourceId\":\"" + event + "\"}")
                .andExpect(status().isCreated());
        create(admin, "{\"name\":\"Bea Tui\",\"companyName\":\"Alpha 100% Ltd\",\"sourceId\":\"" + email + "\"}")
                .andExpect(status().isCreated());

        listNames(admin, "").andExpect(jsonPath("$.items[*].name").value(contains("adam Ng", "Bea Tui", "Cara Lee")));
        listNames(admin, "sort=NAME&direction=DESC")
                .andExpect(jsonPath("$.items[*].name").value(contains("Cara Lee", "Bea Tui", "adam Ng")));
        listNames(admin, "sort=COMPANY")
                .andExpect(jsonPath("$.items[*].name").value(contains("Bea Tui", "Cara Lee", "adam Ng")));
        listNames(admin, "q=0912345").andExpect(jsonPath("$.items[*].name").value(contains("Cara Lee")));
        listNames(admin, "q=builders").andExpect(jsonPath("$.items[*].name").value(contains("Cara Lee")));
        mockMvc.perform(admin.as(get("/api/v1/customers").param("q", "100%")))
                .andExpect(jsonPath("$.items[*].name").value(contains("Bea Tui")));
        mockMvc.perform(admin.as(get("/api/v1/customers").param("q", "1%0")))
                .andExpect(jsonPath("$.total").value(0));
        listNames(admin, "q=_ng@").andExpect(jsonPath("$.items[*].name").value(contains("adam Ng")));
        listNames(admin, "enquiryOnly=true")
                .andExpect(jsonPath("$.items[*].name").value(containsInAnyOrder("adam Ng", "Bea Tui")));
        listNames(admin, "enquiryOnly=false")
                .andExpect(jsonPath("$.items[*].name").value(contains("Cara Lee")));
        listNames(admin, "sourceId=" + event)
                .andExpect(jsonPath("$.items[*].name").value(contains("adam Ng")));
        listNames(admin, "ownerId=" + admin.userId())
                .andExpect(jsonPath("$.items[*].name").value(contains("Cara Lee")));
        listNames(admin, "stageId=" + stageId(admin, "CUSTOMER", "Prospect"))
                .andExpect(jsonPath("$.items[*].name").value(contains("Cara Lee")));
        listNames(admin, "pageSize=2&page=2")
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[*].name").value(contains("Cara Lee")));
    }

    @Test
    void aHiddenEnquiryTypeStaysButCannotBeChosenAnew() throws Exception {
        UUID tenant = testData.createTenant("Customer Hidden Type Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String repair = enquiryTypeId(admin, "Repair");
        String id = createdId(create(
                admin,
                "{\"name\":\"Hana\",\"enquiryTypeId\":\"" + repair + "\",\"sourceId\":\"" + sourceId(admin, "Email")
                        + "\"}"));
        mockMvc.perform(admin.json(
                        put("/api/v1/enquiry-types/" + repair), "{\"name\":\"Repair\",\"active\":false,\"version\":0}"))
                .andExpect(status().isOk());

        mockMvc.perform(admin.json(
                        put("/api/v1/customers/" + id),
                        "{\"name\":\"Hana Wiremu\",\"enquiryTypeId\":\"" + repair + "\",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enquiryType.name").value("Repair"));
        String other =
                createdId(create(admin, "{\"name\":\"Other\",\"sourceId\":\"" + sourceId(admin, "Email") + "\"}"));
        mockMvc.perform(admin.json(
                        put("/api/v1/customers/" + other),
                        "{\"name\":\"Other\",\"enquiryTypeId\":\"" + repair + "\",\"version\":0}"))
                .andExpect(status().isBadRequest());
        // A customer that uses the type keeps it from being deleted
        mockMvc.perform(admin.as(delete("/api/v1/enquiry-types/" + repair)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IN_USE"));
    }

    @Test
    void deletingIsRefusedWhileAColleagueHasOpenWorkAndRecordedWhenDone() throws Exception {
        UUID tenant = testData.createTenant("Customer Delete Ltd");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session colleague = testSessions.signInNewMember(tenant, "Sales rep");
        String source = sourceId(rep, "Email");
        String id = createdId(create(rep, owned("Delete me", source, rep.userId())));
        UUID customer = UUID.fromString(id);

        // An open lead of a colleague the rep cannot see still blocks the delete
        UUID lead = insertLead(tenant, customer, colleague.userId(), source, null);
        mockMvc.perform(rep.as(delete("/api/v1/customers/" + id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_HAS_OPEN_WORK"));
        jdbcClient
                .sql("update leads set stage_id = ?, closed_at = now(), closed_reason = 'Price' where id = ?")
                .params(stage(tenant, "LEAD", "LOST"), lead)
                .update();
        UUID project = insertProject(tenant, customer, colleague.userId(), null);
        mockMvc.perform(rep.as(delete("/api/v1/customers/" + id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_HAS_OPEN_WORK"));
        jdbcClient
                .sql("update projects set completed_at = now() where id = ?")
                .param(project)
                .update();

        mockMvc.perform(rep.as(delete("/api/v1/customers/" + id))).andExpect(status().isNoContent());

        mockMvc.perform(rep.as(get("/api/v1/customers/" + id))).andExpect(status().isNotFound());
        assertNames(rep);
        Timestamp customerDeleted = jdbcClient
                .sql("select deleted_at from customers where id = ?")
                .param(customer)
                .query(Timestamp.class)
                .single();
        Timestamp projectDeleted = jdbcClient
                .sql("select deleted_at from projects where id = ?")
                .param(project)
                .query(Timestamp.class)
                .single();
        assertThat(projectDeleted).isEqualTo(customerDeleted);
        assertThat(jdbcClient
                        .sql("select deleted_at is null from leads where id = ?")
                        .param(lead)
                        .query(Boolean.class)
                        .single())
                .isTrue();
        assertThat(jdbcClient
                        .sql("select count(*) from audit_logs where tenant_id = ? and user_id = ? and action = 'DELETE'"
                                + " and entity_type = 'customers' and entity_id = ?")
                        .params(tenant, rep.userId(), customer)
                        .query(Long.class)
                        .single())
                .isEqualTo(1L);
        mockMvc.perform(rep.as(delete("/api/v1/customers/" + id))).andExpect(status().isNotFound());
    }

    @Test
    void deletingNeedsTheRoleSwitchAndTheCustomerInScope() throws Exception {
        UUID tenant = testData.createTenant("Customer Delete Rights Ltd");
        UUID other = testData.createTenant("Customer Delete Other Ltd");
        jdbcClient
                .sql("update roles set can_delete = false where tenant_id = ? and name = 'Manager'")
                .param(tenant)
                .update();
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session manager = testSessions.signInNewMember(tenant, "Manager");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        String id = createdId(create(admin, owned("Kept", sourceId(admin, "Email"), admin.userId())));

        mockMvc.perform(manager.as(delete("/api/v1/customers/" + id)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(rep.as(delete("/api/v1/customers/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(stranger.as(delete("/api/v1/customers/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(admin.as(get("/api/v1/customers/" + id))).andExpect(status().isOk());
    }

    @Test
    void handingOverMovesOwnerAndTeamWithinTheReach() throws Exception {
        UUID tenant = testData.createTenant("Customer Hand Over Ltd");
        UUID other = testData.createTenant("Customer Hand Over Other Ltd");
        UUID north = testData.createTeam(tenant, "North");
        UUID south = testData.createTeam(tenant, "South");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", north);
        Session teammate = testSessions.signInNewMember(tenant, "Sales rep", north);
        Session southRep = testSessions.signInNewMember(tenant, "Sales rep", south);
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session stranger = testSessions.signInNewMember(other, "Admin");
        Session strangerColleague = testSessions.signInNewMember(other, "Sales rep");
        String source = sourceId(rep, "Email");
        String id = createdId(create(rep, owned("Handed", source, rep.userId())));

        // Outside the rep's "hand over to" reach (TEAM), and a member of another tenant
        handOver(rep, id, southRep.userId(), 0).andExpect(status().isForbidden());
        handOver(rep, id, stranger.userId(), 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        handOver(rep, id, rep.userId(), 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        // Another tenant cannot reach the customer, not even with one of its own members as the target
        handOver(stranger, id, stranger.userId(), 0).andExpect(status().isNotFound());
        handOver(stranger, id, strangerColleague.userId(), 0).andExpect(status().isNotFound());

        handOver(rep, id, teammate.userId(), 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner.id").value(teammate.userId().toString()))
                .andExpect(jsonPath("$.version").value(1));
        // The rep sees only their own customers now; the teammate has it
        mockMvc.perform(rep.as(get("/api/v1/customers/" + id))).andExpect(status().isNotFound());
        mockMvc.perform(teammate.as(get("/api/v1/customers/" + id))).andExpect(status().isOk());
        handOver(teammate, id, rep.userId(), 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"));

        // An admin hands over across teams; the team moves with the owner
        handOver(admin, id, southRep.userId(), 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner.id").value(southRep.userId().toString()));
        assertThat(jdbcClient
                        .sql("select team_id from customers where id = ?")
                        .param(UUID.fromString(id))
                        .query(UUID.class)
                        .single())
                .isEqualTo(south);
    }

    @Test
    void anEnquiryOnlyCustomerGetsTheNewCustomerStatusWhenHandedOver() throws Exception {
        UUID tenant = testData.createTenant("Customer Enquiry Hand Over Ltd");
        jdbcClient
                .sql("update roles set hand_over_scope = 'NONE' where tenant_id = ? and name = 'Manager'")
                .param(tenant)
                .update();
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep");
        Session manager = testSessions.signInNewMember(tenant, "Manager");
        String id =
                createdId(create(admin, "{\"name\":\"Walk in\",\"sourceId\":\"" + sourceId(admin, "Email") + "\"}"));

        handOver(manager, id, manager.userId(), 0).andExpect(status().isForbidden());
        handOver(admin, id, rep.userId(), 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enquiryOnly").value(false))
                .andExpect(jsonPath("$.stage.name").value("Prospect"))
                .andExpect(jsonPath("$.owner.id").value(rep.userId().toString()));
    }

    @Test
    void handingOverNeedsAMemberAndAVersion() throws Exception {
        UUID tenant = testData.createTenant("Customer Hand Over Validation Ltd");
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        String id = createdId(create(admin, owned("Checked", sourceId(admin, "Email"), admin.userId())));

        mockMvc.perform(admin.json(post("/api/v1/customers/" + id + "/hand-over"), "{\"version\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private ResultActions handOver(Session session, String id, UUID toUserId, int version) throws Exception {
        return mockMvc.perform(session.json(
                post("/api/v1/customers/" + id + "/hand-over"),
                "{\"toUserId\":\"" + toUserId + "\",\"version\":" + version + "}"));
    }

    /** A stage of the tenant by kind and outcome; a null outcome takes the first open stage. */
    private UUID stage(UUID tenant, String kind, String outcome) {
        return jdbcClient
                .sql("select id from lifecycle_stages where tenant_id = ? and kind = ? and deleted_at is null"
                        + " and outcome is not distinct from ? order by position limit 1")
                .params(tenant, kind, outcome)
                .query(UUID.class)
                .single();
    }

    private UUID insertLead(UUID tenant, UUID customer, UUID owner, String source, String outcome) {
        UUID id = UUID.randomUUID();
        jdbcClient
                .sql(
                        "insert into leads (id, tenant_id, customer_id, name, person_name, stage_id, source_id,"
                                + " privacy_notice_status, owner_id) values (?, ?, ?, 'Deck', 'Person', ?, ?, 'NOT_REQUIRED', ?)")
                .params(id, tenant, customer, stage(tenant, "LEAD", outcome), UUID.fromString(source), owner)
                .update();
        return id;
    }

    private UUID insertProject(UUID tenant, UUID customer, UUID owner, String outcome) {
        UUID id = UUID.randomUUID();
        jdbcClient
                .sql("insert into projects (id, tenant_id, customer_id, name, stage_id, owner_id)"
                        + " values (?, ?, ?, 'Build', ?, ?)")
                .params(id, tenant, customer, stage(tenant, "PROJECT", outcome), owner)
                .update();
        return id;
    }

    private ResultActions create(Session session, String body) throws Exception {
        return mockMvc.perform(session.json(post("/api/v1/customers"), body));
    }

    private static String createdId(ResultActions result) throws Exception {
        String body =
                result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private static String owned(String name, String sourceId, UUID ownerId) {
        return "{\"name\":\"" + name + "\",\"sourceId\":\"" + sourceId + "\",\"ownerId\":\"" + ownerId + "\"}";
    }

    private void assertNames(Session session, String... names) throws Exception {
        ResultActions result = mockMvc.perform(session.as(get("/api/v1/customers")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(names.length));
        if (names.length > 0) {
            result.andExpect(jsonPath("$.items[*].name").value(contains(names)));
        }
    }

    private ResultActions listNames(Session session, String query) throws Exception {
        return mockMvc.perform(session.as(get("/api/v1/customers?" + query))).andExpect(status().isOk());
    }

    private String sourceId(Session session, String name) throws Exception {
        return idByName(session, "/api/v1/lead-sources?pageSize=100", "$.items", name);
    }

    private String enquiryTypeId(Session session, String name) throws Exception {
        return idByName(session, "/api/v1/enquiry-types?pageSize=100", "$.items", name);
    }

    private String stageId(Session session, String kind, String name) throws Exception {
        return idByName(session, "/api/v1/lifecycle-stages?kind=" + kind, "$", name);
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
