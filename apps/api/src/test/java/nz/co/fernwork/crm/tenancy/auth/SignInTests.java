package nz.co.fernwork.crm.tenancy.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.tenancy.member.MembershipStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class SignInTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    TestData testData;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void oneMembershipEntersTheTenantAndWritesTheAuditLog() throws Exception {
        UUID tenant = testData.createTenant("Kauri Roofing");
        String email = testData.uniqueEmail();
        UUID user = testData.createUser(email);
        testData.addMember(tenant, user, "Manager");

        signIn(email, TestData.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(user.toString()))
                .andExpect(jsonPath("$.currentTenant.id").value(tenant.toString()))
                .andExpect(jsonPath("$.currentTenant.timeZone").value("Pacific/Auckland"))
                .andExpect(jsonPath("$.currentTenant.role.name").value("Manager"))
                .andExpect(jsonPath("$.currentTenant.role.scope").value("TEAM"))
                .andExpect(jsonPath("$.tenants.length()").value(1));

        Integer logins = jdbcClient
                .sql("select count(*) from audit_logs where tenant_id = ? and user_id = ? and action = 'LOGIN'")
                .params(tenant, user)
                .query(Integer.class)
                .single();
        assertThat(logins).isEqualTo(1);
    }

    @Test
    void severalMembershipsWaitForAChoiceAndRefuseTenantDataUntilThen() throws Exception {
        UUID first = testData.createTenant("Alpha Electrical");
        UUID second = testData.createTenant("Beta Electrical");
        String email = testData.uniqueEmail();
        UUID user = testData.createUser(email);
        testData.addMember(first, user, "Sales rep");
        testData.addMember(second, user, "Admin");

        Cookie session = sessionCookie(signIn(email, TestData.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("\"currentTenant\""))))
                .andExpect(jsonPath("$.tenants.length()").value(2))
                .andReturn()
                .getResponse());

        mockMvc.perform(get("/api/v1/customers").cookie(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_REQUIRED"));

        Cookie switched = sessionCookie(mockMvc.perform(put("/api/v1/session/tenant")
                        .cookie(session)
                        .with(this::withCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":\"" + second + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTenant.id").value(second.toString()))
                .andExpect(jsonPath("$.currentTenant.role.admin").value(true))
                .andReturn()
                .getResponse());
        assertThat(switched.getValue()).isNotEqualTo(session.getValue());

        mockMvc.perform(get("/api/v1/session").cookie(switched))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTenant.name").value("Beta Electrical"));
    }

    @Test
    void cannotSwitchToATenantWithoutMembership() throws Exception {
        UUID own = testData.createTenant("Own Plumbing");
        UUID other = testData.createTenant("Other Plumbing");
        String email = testData.uniqueEmail();
        testData.addMember(own, testData.createUser(email), "Admin");
        Cookie session =
                sessionCookie(signIn(email, TestData.PASSWORD).andReturn().getResponse());

        mockMvc.perform(put("/api/v1/session/tenant")
                        .cookie(session)
                        .with(this::withCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":\"" + other + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        mockMvc.perform(get("/api/v1/session").cookie(session))
                .andExpect(jsonPath("$.currentTenant.id").value(own.toString()));
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() throws Exception {
        UUID tenant = testData.createTenant("Same Answer Ltd");
        String email = testData.uniqueEmail();
        testData.addMember(tenant, testData.createUser(email), "Admin");

        signIn(email, "wrong-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        signIn(testData.uniqueEmail(), TestData.PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void fiveFailuresLockTheUserUntilTheLockoutEnds() throws Exception {
        UUID tenant = testData.createTenant("Lockout Ltd");
        String email = testData.uniqueEmail();
        UUID user = testData.createUser(email);
        testData.addMember(tenant, user, "Admin");

        for (int i = 0; i < 5; i++) {
            signIn(email, "wrong-password").andExpect(status().isUnauthorized());
        }
        signIn(email, TestData.PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        jdbcClient
                .sql("update users set lockout_end = now() - interval '1 minute' where id = ?")
                .param(user)
                .update();
        signIn(email, TestData.PASSWORD).andExpect(status().isOk());
    }

    @Test
    void inactiveMembershipSignsInWithoutTenants() throws Exception {
        UUID tenant = testData.createTenant("Inactive Member Ltd");
        String email = testData.uniqueEmail();
        testData.addMember(tenant, testData.createUser(email), "Sales rep", MembershipStatus.INACTIVE);

        signIn(email, TestData.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTenant").doesNotExist())
                .andExpect(jsonPath("$.tenants.length()").value(0));
    }

    @Test
    void deactivatingTheMembershipOrUserWorksOnTheNextRequest() throws Exception {
        UUID tenant = testData.createTenant("Deactivation Ltd");
        String email = testData.uniqueEmail();
        UUID user = testData.createUser(email);
        UUID membership = testData.addMember(tenant, user, "Manager");
        Cookie session =
                sessionCookie(signIn(email, TestData.PASSWORD).andReturn().getResponse());

        jdbcClient
                .sql("update tenant_memberships set status = 'INACTIVE' where id = ?")
                .param(membership)
                .update();
        mockMvc.perform(get("/api/v1/session").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTenant").doesNotExist());

        jdbcClient
                .sql("update users set is_active = false where id = ?")
                .param(user)
                .update();
        mockMvc.perform(get("/api/v1/session").cookie(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void signOutEndsTheSession() throws Exception {
        UUID tenant = testData.createTenant("Sign Out Ltd");
        String email = testData.uniqueEmail();
        testData.addMember(tenant, testData.createUser(email), "Admin");
        Cookie session =
                sessionCookie(signIn(email, TestData.PASSWORD).andReturn().getResponse());

        mockMvc.perform(post("/api/v1/auth/logout").cookie(session).with(this::withCsrf))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/session").cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void requestsWithoutSessionGetUnauthorizedAndACsrfCookie() throws Exception {
        MockHttpServletResponse response = mockMvc.perform(get("/api/v1/session"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andReturn()
                .getResponse();
        assertThat(response.getContentType()).contains("application/problem+json");
        assertThat(response.getCookie("XSRF-TOKEN")).isNotNull();
    }

    @Test
    void signInNeedsTheCsrfToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"someone@example.com\",\"password\":\"x\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void invalidSignInRequestListsTheFields() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(this::withCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void signingInOverAnotherSessionStartsAFreshOne() throws Exception {
        UUID first = testData.createTenant("First Ltd");
        UUID second = testData.createTenant("Second Ltd");
        String emailA = testData.uniqueEmail();
        testData.addMember(first, testData.createUser(emailA), "Admin");
        String emailB = testData.uniqueEmail();
        UUID userB = testData.createUser(emailB);
        testData.addMember(first, userB, "Sales rep");
        testData.addMember(second, userB, "Sales rep");
        Cookie sessionA =
                sessionCookie(signIn(emailA, TestData.PASSWORD).andReturn().getResponse());

        MockHttpServletResponse signedInB = mockMvc.perform(post("/api/v1/auth/login")
                        .cookie(sessionA)
                        .with(this::withCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(emailB, TestData.PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("\"currentTenant\""))))
                .andReturn()
                .getResponse();
        Cookie sessionB = sessionCookie(signedInB);
        assertThat(sessionB.getValue()).isNotEqualTo(sessionA.getValue());
        assertThat(signedInB.getCookie("XSRF-TOKEN")).isNotNull();

        mockMvc.perform(get("/api/v1/customers").cookie(sessionB))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_REQUIRED"));
        mockMvc.perform(get("/api/v1/session").cookie(sessionA)).andExpect(status().isUnauthorized());
    }

    @Test
    void cannotEnterWithAnInactiveMembershipOrASuspendedTenant() throws Exception {
        UUID own = testData.createTenant("Home Base Ltd");
        UUID inactive = testData.createTenant("Inactive Ltd");
        UUID suspended = testData.createTenant("Suspended Ltd");
        String email = testData.uniqueEmail();
        UUID user = testData.createUser(email);
        testData.addMember(own, user, "Admin");
        testData.addMember(inactive, user, "Admin", MembershipStatus.INACTIVE);
        testData.addMember(suspended, user, "Admin");
        jdbcClient
                .sql("update tenants set status = ? where id = ?")
                .params("SUSPENDED", suspended)
                .update();

        Cookie session = sessionCookie(signIn(email, TestData.PASSWORD)
                .andExpect(jsonPath("$.tenants.length()").value(1))
                .andReturn()
                .getResponse());
        for (UUID refused : new UUID[] {inactive, suspended}) {
            mockMvc.perform(put("/api/v1/session/tenant")
                            .cookie(session)
                            .with(this::withCsrf)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tenantId\":\"" + refused + "\"}"))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void deletedMembershipOrRoleIsNotOffered() throws Exception {
        UUID withDeletedMembership = testData.createTenant("Deleted Membership Ltd");
        UUID withDeletedRole = testData.createTenant("Deleted Role Ltd");
        String email = testData.uniqueEmail();
        UUID user = testData.createUser(email);
        UUID membership = testData.addMember(withDeletedMembership, user, "Admin");
        testData.addMember(withDeletedRole, user, "Manager");
        jdbcClient
                .sql("update tenant_memberships set deleted_at = now() where id = ?")
                .param(membership)
                .update();
        jdbcClient
                .sql("update roles set deleted_at = now() where tenant_id = ? and name = ?")
                .params(withDeletedRole, "Manager")
                .update();

        signIn(email, TestData.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenants.length()").value(0));
    }

    @Test
    void deletedTeamKeepsTheMembersTeamButHidesItsName() throws Exception {
        UUID tenant = testData.createTenant("Deleted Team Ltd");
        String email = testData.uniqueEmail();
        UUID user = testData.createUser(email);
        testData.memberInTeam(tenant, user, "Manager", "Auckland");
        jdbcClient
                .sql("update teams set deleted_at = now() where tenant_id = ?")
                .param(tenant)
                .update();

        signIn(email, TestData.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTenant.id").value(tenant.toString()))
                .andExpect(content().string(not(containsString("\"team\""))));
    }

    private ResultActions signIn(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .with(this::withCsrf)
                .contentType(MediaType.APPLICATION_JSON)
                .content(signInBody(email, password)));
    }

    private static String signInBody(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    /**
     * Like the app: the XSRF-TOKEN cookie from a first request, sent back in the X-XSRF-TOKEN header.
     * Keeps the session cookie the request already has.
     */
    private MockHttpServletRequest withCsrf(MockHttpServletRequest request) {
        try {
            Cookie token = mockMvc.perform(get("/api/v1/session"))
                    .andReturn()
                    .getResponse()
                    .getCookie("XSRF-TOKEN");
            Cookie[] existing = request.getCookies() == null ? new Cookie[0] : request.getCookies();
            Cookie[] cookies = Arrays.copyOf(existing, existing.length + 1);
            cookies[existing.length] = token;
            request.setCookies(cookies);
            request.addHeader("X-XSRF-TOKEN", token.getValue());
            return request;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The last crm_session cookie set: the id changes at sign-in and when entering a tenant. */
    private static Cookie sessionCookie(MockHttpServletResponse response) {
        return Arrays.stream(response.getCookies())
                .filter(cookie -> cookie.getName().equals("crm_session"))
                .reduce((first, second) -> second)
                .orElseThrow();
    }
}
