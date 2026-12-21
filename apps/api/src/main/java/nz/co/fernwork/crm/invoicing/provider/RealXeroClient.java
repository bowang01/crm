package nz.co.fernwork.crm.invoicing.provider;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Xero through its identity service (OAuth 2.0 authorisation code flow, client id and secret) and the Accounting
 * API (docs/adr/0009). Answer bodies are never read for errors or logged: they can echo names and addresses.
 */
public class RealXeroClient implements XeroClient {

    private final RestClient identityClient;
    private final RestClient apiClient;
    private final String authorizeUrl;
    private final String clientId;
    private final String clientSecret;
    private final String scopes;

    public RealXeroClient(
            RestClient identityClient,
            RestClient apiClient,
            String authorizeUrl,
            String clientId,
            String clientSecret,
            String scopes) {
        this.identityClient = identityClient;
        this.apiClient = apiClient;
        this.authorizeUrl = authorizeUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.scopes = scopes;
    }

    @Override
    public boolean local() {
        return false;
    }

    @Override
    public String authorizationUrl(String redirectUri, String state) {
        return authorizeUrl
                + "?response_type=code"
                + "&client_id=" + encode(clientId)
                + "&redirect_uri=" + encode(redirectUri)
                + "&scope=" + encode(scopes)
                + "&state=" + encode(state);
    }

    @Override
    public XeroTokens exchangeCode(String code, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        XeroTokens tokens = token(form);
        return new XeroTokens(
                tokens.refreshToken(),
                tokens.accessToken(),
                tokens.expiresInSeconds(),
                organisation(tokens.accessToken()));
    }

    @Override
    public XeroTokens refresh(String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        return token(form);
    }

    @Override
    public Optional<String> findContactByEmail(String accessToken, String xeroTenantId, String email) {
        if (email.contains("\"") || email.contains("\\")) {
            return Optional.empty();
        }
        JsonNode answer = api(() -> apiClient
                .get()
                .uri("/Contacts?where={where}", "EmailAddress==\"" + email + "\"")
                .headers(headers -> auth(headers, accessToken, xeroTenantId))
                .retrieve()
                .body(JsonNode.class));
        JsonNode contacts = answer == null ? null : answer.path("Contacts");
        if (contacts == null || !contacts.isArray() || contacts.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(contacts.get(0).path("ContactID").asString());
    }

    @Override
    public String createContact(
            String accessToken, String xeroTenantId, String name, Optional<String> email, Optional<String> phone) {
        Map<String, Object> contact = new LinkedHashMap<>();
        contact.put("Name", name);
        email.ifPresent(address -> contact.put("EmailAddress", address));
        phone.ifPresent(
                number -> contact.put("Phones", List.of(Map.of("PhoneType", "DEFAULT", "PhoneNumber", number))));
        JsonNode answer = api(() -> apiClient
                .post()
                .uri("/Contacts")
                .headers(headers -> auth(headers, accessToken, xeroTenantId))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("Contacts", List.of(contact)))
                .retrieve()
                .body(JsonNode.class));
        JsonNode contacts = answer == null ? null : answer.path("Contacts");
        if (contacts == null
                || !contacts.isArray()
                || contacts.isEmpty()
                || !contacts.get(0).hasNonNull("ContactID")) {
            throw new XeroException(XeroException.UNAVAILABLE, true);
        }
        return contacts.get(0).get("ContactID").asString();
    }

    @Override
    public XeroInvoice createInvoice(
            String accessToken, String xeroTenantId, InvoiceDraft draft, String idempotencyKey) {
        Map<String, Object> invoice = new LinkedHashMap<>();
        invoice.put("Type", "ACCREC");
        invoice.put("Contact", Map.of("ContactID", draft.contactId()));
        invoice.put("DateString", draft.date().toString());
        invoice.put("DueDateString", draft.dueDate().toString());
        invoice.put("LineAmountTypes", "Exclusive");
        invoice.put("CurrencyCode", draft.currency());
        invoice.put("Status", "DRAFT");
        List<Map<String, Object>> lines = new ArrayList<>();
        for (DraftLine line : draft.lines()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("Description", line.description());
            item.put("Quantity", line.quantity());
            item.put("UnitAmount", line.unitPrice());
            item.put("AccountCode", draft.accountCode());
            item.put("TaxType", draft.taxType());
            lines.add(item);
        }
        invoice.put("LineItems", lines);
        JsonNode answer = api(() -> apiClient
                .post()
                .uri("/Invoices")
                .headers(headers -> {
                    auth(headers, accessToken, xeroTenantId);
                    headers.add("Idempotency-Key", idempotencyKey);
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("Invoices", List.of(invoice)))
                .retrieve()
                .body(JsonNode.class));
        List<XeroInvoice> made = parseInvoices(answer);
        if (made.isEmpty()) {
            throw new XeroException(XeroException.UNAVAILABLE, true);
        }
        return made.get(0);
    }

    @Override
    public List<XeroInvoice> getInvoices(String accessToken, String xeroTenantId, List<String> invoiceIds) {
        if (invoiceIds.isEmpty()) {
            return List.of();
        }
        JsonNode answer = api(() -> apiClient
                .get()
                .uri("/Invoices?IDs={ids}", String.join(",", invoiceIds))
                .headers(headers -> auth(headers, accessToken, xeroTenantId))
                .retrieve()
                .body(JsonNode.class));
        return parseInvoices(answer);
    }

    /** The invoices of an answer of the Invoices endpoint. Package-private for the unit test. */
    static List<XeroInvoice> parseInvoices(JsonNode answer) {
        List<XeroInvoice> invoices = new ArrayList<>();
        JsonNode items = answer == null ? null : answer.path("Invoices");
        if (items == null || !items.isArray()) {
            return invoices;
        }
        for (JsonNode item : items) {
            if (!item.hasNonNull("InvoiceID") || !item.hasNonNull("Status")) {
                continue;
            }
            String due = item.path("DueDateString").isString()
                    ? item.get("DueDateString").asString()
                    : "";
            if (due.length() < 10) {
                continue;
            }
            invoices.add(new XeroInvoice(
                    item.get("InvoiceID").asString(),
                    item.hasNonNull("InvoiceNumber")
                            ? Optional.of(item.get("InvoiceNumber").asString())
                            : Optional.empty(),
                    item.get("Status").asString(),
                    LocalDate.parse(due.substring(0, 10)),
                    amount(item, "SubTotal"),
                    amount(item, "TotalTax"),
                    amount(item, "Total"),
                    amount(item, "AmountDue"),
                    amount(item, "AmountPaid")));
        }
        return invoices;
    }

    private static BigDecimal amount(JsonNode item, String field) {
        return item.hasNonNull(field)
                ? new BigDecimal(item.get(field).asString()).setScale(2, java.math.RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2);
    }

    private XeroTokens token(MultiValueMap<String, String> form) {
        try {
            JsonNode answer = identityClient
                    .post()
                    .headers(headers -> headers.setBasicAuth(clientId, clientSecret))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
            if (answer == null || !answer.hasNonNull("access_token") || !answer.hasNonNull("refresh_token")) {
                throw new XeroException(XeroException.UNAVAILABLE, true);
            }
            return new XeroTokens(
                    answer.get("refresh_token").asString(),
                    answer.get("access_token").asString(),
                    answer.path("expires_in").asLong(1800),
                    Optional.empty());
        } catch (RestClientResponseException e) {
            throw failure(e.getStatusCode(), true);
        } catch (RestClientException e) {
            throw new XeroException(XeroException.UNAVAILABLE, true);
        }
    }

    /** The organisation that was just connected: the most recently changed one of the connections list. */
    private Optional<Organisation> organisation(String accessToken) {
        JsonNode connections = api(() -> apiClient
                .get()
                .uri("https://api.xero.com/connections")
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .body(JsonNode.class));
        if (connections == null || !connections.isArray()) {
            return Optional.empty();
        }
        Organisation best = null;
        String bestUpdated = "";
        for (JsonNode connection : connections) {
            if (!"ORGANISATION".equals(connection.path("tenantType").asString(""))
                    || !connection.hasNonNull("tenantId")) {
                continue;
            }
            String updated = connection.path("updatedDateUtc").asString("");
            if (best == null || updated.compareTo(bestUpdated) > 0) {
                best = new Organisation(
                        connection.get("tenantId").asString(),
                        connection.path("tenantName").asString(""));
                bestUpdated = updated;
            }
        }
        return Optional.ofNullable(best);
    }

    private <T> T api(Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientResponseException e) {
            throw failure(e.getStatusCode(), false);
        } catch (RestClientException e) {
            throw new XeroException(XeroException.UNAVAILABLE, true);
        }
    }

    private static void auth(org.springframework.http.HttpHeaders headers, String accessToken, String xeroTenantId) {
        headers.setBearerAuth(accessToken);
        headers.add("Xero-tenant-id", xeroTenantId);
        headers.add("Accept", "application/json");
    }

    private static XeroException failure(HttpStatusCode status, boolean tokenEndpoint) {
        int code = status.value();
        if (code == 401 || (tokenEndpoint && (code == 400 || code == 403))) {
            return new XeroException(XeroException.AUTH, false);
        }
        if (code == 429 || code >= 500 || code == 408) {
            return new XeroException(XeroException.UNAVAILABLE, true);
        }
        return new XeroException(XeroException.REJECTED, false);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
