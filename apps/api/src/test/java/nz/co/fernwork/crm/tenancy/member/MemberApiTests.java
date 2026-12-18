package nz.co.fernwork.crm.tenancy.member;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class MemberApiTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    TestSessions testSessions;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void theCreateReachFollowsTheRole() throws Exception {
        UUID tenant = testData.createTenant("Member Reach Ltd");
        UUID north = testData.createTeam(tenant, "North");
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", north);
        Session manager = testSessions.signInNewMember(tenant, "Manager", north);
        Session admin = testSessions.signInNewMember(tenant, "Admin");
        UUID inactive = testData.createUser(testData.uniqueEmail());
        testData.addMember(tenant, inactive, "Sales rep", MembershipStatus.INACTIVE);

        mockMvc.perform(rep.as(get("/api/v1/members")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(rep.as(get("/api/v1/members?reach=CREATE")))
                .andExpect(jsonPath("$.items[*].id")
                        .value(containsInAnyOrder(rep.userId().toString())));
        mockMvc.perform(manager.as(get("/api/v1/members?reach=CREATE")))
                .andExpect(jsonPath("$.items[*].id")
                        .value(containsInAnyOrder(
                                rep.userId().toString(), manager.userId().toString())))
                .andExpect(jsonPath("$.items[0].team.name").value("North"));
        mockMvc.perform(admin.as(get("/api/v1/members?reach=CREATE")))
                .andExpect(jsonPath("$.total").value(3));
        mockMvc.perform(admin.as(get("/api/v1/members?q=nobody-has-this-name")))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void theHandOverReachFollowsTheRole() throws Exception {
        UUID tenant = testData.createTenant("Member Hand Over Reach Ltd");
        UUID north = testData.createTeam(tenant, "North");
        UUID south = testData.createTeam(tenant, "South");
        jdbcClient
                .sql("update roles set hand_over_scope = 'NONE' where tenant_id = ? and name = 'Manager'")
                .param(tenant)
                .update();
        Session rep = testSessions.signInNewMember(tenant, "Sales rep", north);
        Session teammate = testSessions.signInNewMember(tenant, "Sales rep", north);
        Session southRep = testSessions.signInNewMember(tenant, "Sales rep", south);
        Session loner = testSessions.signInNewMember(tenant, "Sales rep");
        Session manager = testSessions.signInNewMember(tenant, "Manager", north);
        Session admin = testSessions.signInNewMember(tenant, "Admin");

        // Sales rep: TEAM, its own team including the manager
        mockMvc.perform(rep.as(get("/api/v1/members?reach=HAND_OVER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id")
                        .value(containsInAnyOrder(
                                rep.userId().toString(),
                                teammate.userId().toString(),
                                manager.userId().toString())));
        // Without a team TEAM is only themselves
        mockMvc.perform(loner.as(get("/api/v1/members?reach=HAND_OVER")))
                .andExpect(jsonPath("$.items[*].id")
                        .value(containsInAnyOrder(loner.userId().toString())));
        mockMvc.perform(manager.as(get("/api/v1/members?reach=HAND_OVER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(admin.as(get("/api/v1/members?reach=HAND_OVER")))
                .andExpect(jsonPath("$.total").value(6));
        mockMvc.perform(southRep.as(get("/api/v1/members?reach=HAND_OVER")))
                .andExpect(jsonPath("$.items[*].id")
                        .value(containsInAnyOrder(southRep.userId().toString())));
    }

    @Test
    void membersOfAnotherTenantAreNotListed() throws Exception {
        UUID tenantA = testData.createTenant("Member Tenant A");
        UUID tenantB = testData.createTenant("Member Tenant B");
        Session adminA = testSessions.signInNewMember(tenantA, "Admin");
        testSessions.signInNewMember(tenantB, "Admin");

        mockMvc.perform(adminA.as(get("/api/v1/members")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(adminA.userId().toString()));
    }
}
