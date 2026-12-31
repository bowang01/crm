package nz.co.fernwork.crm.pool.meta.provider;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.MissingNode;

/**
 * Meta through Facebook Login (authorisation code flow, app id and secret) and the Graph API
 * (docs/adr/0013-lead-ad-intake.md). Only the codes of a failed answer are read and logged, with the step; never a message, a name or a token.
 */
public class RealMetaClient implements MetaClient {

    private static final Logger LOG = LoggerFactory.getLogger(RealMetaClient.class);

    /** Requests for the admin's Pages, 100 each: up to 1000 Pages. */
    private static final int MAX_PAGE_REQUESTS = 10;

    private final RestClient graphClient;
    private final String dialogUrl;
    private final String appId;
    private final String appSecret;
    private final String scopes;

    public RealMetaClient(RestClient graphClient, String dialogUrl, String appId, String appSecret, String scopes) {
        this.graphClient = graphClient;
        this.dialogUrl = dialogUrl;
        this.appId = appId;
        this.appSecret = appSecret;
        this.scopes = scopes;
    }

    @Override
    public boolean local() {
        return false;
    }

    @Override
    public String authorizationUrl(String redirectUri, String state) {
        return dialogUrl
                + "?client_id=" + encode(appId)
                + "&redirect_uri=" + encode(redirectUri)
                + "&state=" + encode(state)
                + "&response_type=code"
                + "&scope=" + encode(scopes);
    }

    @Override
    public String exchangeCode(String code, String redirectUri) {
        JsonNode shortLived = call(
                "exchange code",
                () -> graphClient
                        .get()
                        .uri(
                                "/oauth/access_token?client_id={id}&redirect_uri={uri}&client_secret={secret}&code={code}",
                                appId,
                                redirectUri,
                                appSecret,
                                code)
                        .retrieve()
                        .body(JsonNode.class));
        String token = text(shortLived, "access_token").orElseThrow(() -> new MetaException(MetaException.REJECTED));
        JsonNode longLived = call(
                "long-lived token",
                () -> graphClient
                        .get()
                        .uri(
                                "/oauth/access_token?grant_type=fb_exchange_token&client_id={id}&client_secret={secret}"
                                        + "&fb_exchange_token={token}",
                                appId,
                                appSecret,
                                token)
                        .retrieve()
                        .body(JsonNode.class));
        return text(longLived, "access_token").orElseThrow(() -> new MetaException(MetaException.REJECTED));
    }

    @Override
    public List<PageAccess> pages(String userToken) {
        List<PageAccess> pages = new ArrayList<>();
        Optional<String> after = Optional.empty();
        // Pages come 100 at a time; at most MAX_PAGE_REQUESTS requests, so a strange answer cannot loop forever
        for (int request = 0; request < MAX_PAGE_REQUESTS; request++) {
            String query = "/me/accounts?fields=id,name,access_token&limit=100&appsecret_proof={proof}"
                    + (after.isPresent() ? "&after={after}" : "");
            Object[] values =
                    after.isPresent() ? new Object[] {proof(userToken), after.get()} : new Object[] {proof(userToken)};
            JsonNode answer = call(
                    "list pages",
                    () -> graphClient
                            .get()
                            .uri(query, values)
                            .headers(headers -> headers.setBearerAuth(userToken))
                            .retrieve()
                            .body(JsonNode.class));
            if (answer == null) {
                break;
            }
            for (JsonNode page : answer.path("data")) {
                Optional<String> id = text(page, "id");
                Optional<String> token = text(page, "access_token");
                if (id.isPresent() && token.isPresent()) {
                    pages.add(new PageAccess(id.get(), text(page, "name").orElse(id.get()), token.get()));
                }
            }
            after = text(answer.path("paging").path("cursors"), "after");
            if (answer.path("paging").path("next").isMissingNode() || after.isEmpty()) {
                break;
            }
        }
        return pages;
    }

    @Override
    public void subscribe(String pageId, String pageToken) {
        JsonNode answer = call(
                "subscribe page",
                () -> graphClient
                        .post()
                        .uri(
                                "/{page}/subscribed_apps?subscribed_fields=leadgen&appsecret_proof={proof}",
                                pageId,
                                proof(pageToken))
                        .headers(headers -> headers.setBearerAuth(pageToken))
                        .retrieve()
                        .body(JsonNode.class));
        if (answer == null || !answer.path("success").asBoolean(false)) {
            throw new MetaException(MetaException.REJECTED);
        }
    }

    @Override
    public MetaLead fetchLead(String leadgenId, String pageToken) {
        JsonNode answer = call(
                "fetch lead",
                () -> graphClient
                        .get()
                        .uri(
                                "/{lead}?fields=id,form_id,platform,field_data&appsecret_proof={proof}",
                                leadgenId,
                                proof(pageToken))
                        .headers(headers -> headers.setBearerAuth(pageToken))
                        .retrieve()
                        .body(JsonNode.class));
        if (answer == null) {
            throw new MetaException(MetaException.UNAVAILABLE);
        }
        return lead(answer, leadgenId);
    }

    /** A lead from its Graph API answer. Package-private for the unit test. */
    static MetaLead lead(JsonNode answer, String leadgenId) {
        List<Field> fields = new ArrayList<>();
        for (JsonNode field : answer.path("field_data")) {
            Optional<String> name = text(field, "name");
            if (name.isEmpty()) {
                continue;
            }
            List<String> values = new ArrayList<>();
            for (JsonNode value : field.path("values")) {
                if (value.isValueNode()) {
                    values.add(value.asString());
                }
            }
            fields.add(new Field(name.get(), values));
        }
        return new MetaLead(
                text(answer, "id").orElse(leadgenId), text(answer, "form_id"), text(answer, "platform"), fields);
    }

    private static Optional<String> text(JsonNode node, String field) {
        if (node == null) {
            return Optional.empty();
        }
        JsonNode value = node.path(field);
        return value.isValueNode() && !value.isNull()
                ? Optional.of(value.asString()).filter(text -> !text.isBlank())
                : Optional.empty();
    }

    /**
     * One Graph API request. A failure is logged with the step, the HTTP status and Meta's error code and subcode, or
     * the exception's class: never its message, which can hold the address with a code, token or the app secret.
     */
    private static <T> T call(String step, Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            JsonNode error = graphError(e);
            int graphCode = error.path("code").asInt(0);
            LOG.warn(
                    "Meta {} failed: HTTP {}, error code {}, subcode {}",
                    step,
                    e.getStatusCode().value(),
                    graphCode,
                    error.path("error_subcode").asInt(0));
            throw new MetaException(MetaException.classify(e.getStatusCode().value(), graphCode));
        } catch (RestClientException e) {
            LOG.warn(
                    "Meta {} failed: {} (cause {})",
                    step,
                    e.getClass().getSimpleName(),
                    rootCause(e).getClass().getSimpleName());
            throw new MetaException(MetaException.UNAVAILABLE);
        }
    }

    private static Throwable rootCause(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }

    /** The error object of a Graph API answer, or a missing node. Only codes are read from it, never the message. */
    private static JsonNode graphError(RestClientResponseException e) {
        try {
            JsonNode body = e.getResponseBodyAs(JsonNode.class);
            return body == null ? MissingNode.getInstance() : body.path("error");
        } catch (RuntimeException unreadable) {
            return MissingNode.getInstance();
        }
    }

    /**
     * appsecret_proof: the hex HMAC-SHA256 of the access token with the app secret. Meta checks it on server calls
     * when the app requires it, so a stolen token alone cannot be used from elsewhere.
     */
    private String proof(String accessToken) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(accessToken.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available");
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
