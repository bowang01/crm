package nz.co.fernwork.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import java.util.UUID;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/** Signs in a new member through the API and sends requests as them, with the CSRF token like the app. */
@TestComponent
public class TestSessions {

    /** A signed-in member: their session cookie and the CSRF cookie of that session. */
    public record Session(UUID userId, Cookie session, Cookie csrf) {

        /** Adds the cookies and, for requests that change data, the CSRF header. */
        public MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request) {
            return request.cookie(session, csrf).header("X-XSRF-TOKEN", csrf.getValue());
        }

        /** The same for an upload (multipart). */
        public MockMultipartHttpServletRequestBuilder as(MockMultipartHttpServletRequestBuilder request) {
            return request.cookie(session, csrf).header("X-XSRF-TOKEN", csrf.getValue());
        }

        public MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
            return as(request).contentType(MediaType.APPLICATION_JSON).content(body);
        }
    }

    private final MockMvc mockMvc;
    private final TestData testData;

    TestSessions(MockMvc mockMvc, TestData testData) {
        this.mockMvc = mockMvc;
        this.testData = testData;
    }

    /** A new user with the role in the tenant, signed in and inside the tenant. */
    public Session signInNewMember(UUID tenantId, String roleName) throws Exception {
        String email = testData.uniqueEmail();
        UUID userId = testData.createUser(email);
        testData.addMember(tenantId, userId, roleName);
        return signIn(email, userId);
    }

    /** A new user with the role in an existing team of the tenant, signed in and inside the tenant. */
    public Session signInNewMember(UUID tenantId, String roleName, UUID teamId) throws Exception {
        String email = testData.uniqueEmail();
        UUID userId = testData.createUser(email);
        testData.addMemberToTeam(tenantId, userId, roleName, teamId);
        return signIn(email, userId);
    }

    private Session signIn(String email, UUID userId) throws Exception {
        Cookie csrf = mockMvc.perform(get("/api/v1/session"))
                .andReturn()
                .getResponse()
                .getCookie("XSRF-TOKEN");
        MockHttpServletResponse response = mockMvc.perform(post("/api/v1/auth/login")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + TestData.PASSWORD + "\"}"))
                .andReturn()
                .getResponse();
        if (response.getStatus() != 200) {
            throw new IllegalStateException("Sign-in failed with " + response.getStatus());
        }
        Cookie session = last(response, "crm_session");
        Cookie newCsrf = last(response, "XSRF-TOKEN");
        return new Session(userId, session, newCsrf);
    }

    private static Cookie last(MockHttpServletResponse response, String name) {
        return Arrays.stream(response.getCookies())
                .filter(cookie ->
                        cookie.getName().equals(name) && !cookie.getValue().isEmpty())
                .reduce((first, second) -> second)
                .orElseThrow(() -> new IllegalStateException("No cookie " + name));
    }
}
