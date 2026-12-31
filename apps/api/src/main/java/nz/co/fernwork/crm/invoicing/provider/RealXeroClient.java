package nz.co.fernwork.crm.invoicing.provider;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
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

    private static final Pattern XERO_ID = Pattern.compile("(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");

    /** If-Modified-Since as the Accounting API documents it: a UTC timestamp, yyyy-mm-ddThh:mm:ss. */
    private static final DateTimeFormatter MODIFIED_SINCE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);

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
        draft.reference().ifPresent(reference -> invoice.put("Reference", reference));
        draft.brandingThemeId().ifPresent(theme -> invoice.put("BrandingThemeID", theme));
        invoice.put("LineAmountTypes", draft.lineAmountTypes());
        invoice.put("CurrencyCode", draft.currency());
        invoice.put("Status", draft.status());
        List<Map<String, Object>> lines = new ArrayList<>();
        for (DraftLine line : draft.lines()) {
            Map<String, Object> item = new LinkedHashMap<>();
            line.itemCode().ifPresent(code -> item.put("ItemCode", code));
            item.put("Description", line.description());
            item.put("Quantity", line.quantity());
            item.put("UnitAmount", line.unitPrice());
            if (line.discountPercent().signum() > 0) {
                item.put("DiscountRate", line.discountPercent());
            }
            item.put("AccountCode", line.accountCode());
            line.taxType().ifPresent(taxType -> item.put("TaxType", taxType));
            if (!line.tracking().isEmpty()) {
                item.put(
                        "Tracking",
                        line.tracking().stream()
                                .map(tracking -> Map.of(
                                        "TrackingCategoryID", tracking.categoryId(),
                                        "Name", tracking.category(),
                                        "TrackingOptionID", tracking.optionId(),
                                        "Option", tracking.option()))
                                .toList());
            }
            lines.add(item);
        }
        invoice.put("LineItems", lines);
        JsonNode answer = api(() -> apiClient
                .post()
                .uri("/Invoices?unitdp=4")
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
    public void changeInvoiceStatus(String accessToken, String xeroTenantId, String invoiceId, String status) {
        api(() -> apiClient
                .post()
                .uri("/Invoices/{id}", invoiceId)
                .headers(headers -> auth(headers, accessToken, xeroTenantId))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("InvoiceID", invoiceId, "Status", status))
                .retrieve()
                .toBodilessEntity());
    }

    @Override
    public void recordPayment(String accessToken, String xeroTenantId, PaymentDraft payment, String idempotencyKey) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("Invoice", Map.of("InvoiceID", payment.invoiceId()));
        body.put("Account", Map.of("AccountID", payment.accountId()));
        body.put("Date", payment.date().toString());
        body.put("Amount", payment.amount());
        payment.reference().ifPresent(reference -> body.put("Reference", reference));
        api(() -> apiClient
                .put()
                .uri("/Payments")
                .headers(headers -> {
                    auth(headers, accessToken, xeroTenantId);
                    headers.add("Idempotency-Key", idempotencyKey);
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("Payments", List.of(body)))
                .retrieve()
                .toBodilessEntity());
    }

    @Override
    public List<XeroInvoice> getInvoices(String accessToken, String xeroTenantId, List<String> invoiceIds) {
        List<String> xeroIds =
                invoiceIds.stream().filter(RealXeroClient::isXeroId).toList();
        if (xeroIds.isEmpty()) {
            return List.of();
        }
        JsonNode answer = api(() -> apiClient
                .get()
                .uri("/Invoices?IDs={ids}", String.join(",", xeroIds))
                .headers(headers -> auth(headers, accessToken, xeroTenantId))
                .retrieve()
                .body(JsonNode.class));
        return parseInvoices(answer);
    }

    @Override
    public ChangedInvoices getChangedInvoices(String accessToken, String xeroTenantId, Instant since, int page) {
        // Xero answers 304 without a body when nothing changed
        JsonNode answer = api(() -> apiClient
                .get()
                .uri("/Invoices?page={page}&pageSize={size}&createdByMyApp=true", page, CHANGED_PAGE_SIZE)
                .headers(headers -> {
                    auth(headers, accessToken, xeroTenantId);
                    headers.add("If-Modified-Since", modifiedSince(since));
                })
                .retrieve()
                .body(JsonNode.class));
        int returned = answer == null ? 0 : answer.path("Invoices").size();
        return new ChangedInvoices(parseInvoices(answer), returned >= CHANGED_PAGE_SIZE);
    }

    /** The header value for a moment, to the second. Package-private for the unit test. */
    static String modifiedSince(Instant since) {
        return MODIFIED_SINCE.format(since.truncatedTo(ChronoUnit.SECONDS));
    }

    @Override
    public XeroInvoiceSettings getInvoiceSettings(String accessToken, String xeroTenantId) {
        JsonNode accounts = list("/Accounts", accessToken, xeroTenantId);
        return new XeroInvoiceSettings(
                RealXeroSettingsParser.brandingThemes(list("/BrandingThemes", accessToken, xeroTenantId)),
                RealXeroSettingsParser.accounts(accounts),
                RealXeroSettingsParser.taxRates(list("/TaxRates", accessToken, xeroTenantId)),
                RealXeroSettingsParser.items(list("/Items?unitdp=4", accessToken, xeroTenantId)),
                RealXeroSettingsParser.trackingCategories(list("/TrackingCategories", accessToken, xeroTenantId)),
                RealXeroSettingsParser.paymentAccounts(accounts));
    }

    private JsonNode list(String path, String accessToken, String xeroTenantId) {
        JsonNode answer = api(() -> apiClient
                .get()
                .uri(path)
                .headers(headers -> auth(headers, accessToken, xeroTenantId))
                .retrieve()
                .body(JsonNode.class));
        if (answer == null) {
            throw new XeroException(XeroException.UNAVAILABLE, true);
        }
        return answer;
    }

    @Override
    public Optional<XeroInvoiceDocument> getInvoice(String accessToken, String xeroTenantId, String invoiceId) {
        if (!isXeroId(invoiceId)) {
            return Optional.empty();
        }
        // Xero answers with prices of up to 4 decimals only when asked for them
        return parseDocument(list("/Invoices/" + invoiceId + "?unitdp=4", accessToken, xeroTenantId));
    }

    /** The first invoice of an answer, with its lines. Package-private for the unit test. */
    static Optional<XeroInvoiceDocument> parseDocument(JsonNode answer) {
        List<XeroInvoice> invoices = parseInvoices(answer);
        if (invoices.isEmpty()) {
            return Optional.empty();
        }
        JsonNode item = answer.path("Invoices").get(0);
        List<XeroInvoiceDocument.Line> lines = new ArrayList<>();
        for (JsonNode line : item.path("LineItems")) {
            List<XeroInvoiceDocument.Tracking> tracking = new ArrayList<>();
            for (JsonNode category : line.path("Tracking")) {
                tracking.add(new XeroInvoiceDocument.Tracking(
                        category.path("Name").asString(""),
                        category.path("Option").asString("")));
            }
            lines.add(new XeroInvoiceDocument.Line(
                    text(line, "ItemCode"),
                    line.path("Description").asString(""),
                    number(line, "Quantity"),
                    number(line, "UnitAmount"),
                    number(line, "DiscountRate").orElse(BigDecimal.ZERO),
                    text(line, "AccountCode"),
                    text(line, "TaxType"),
                    amount(line, "TaxAmount"),
                    amount(line, "LineAmount"),
                    tracking));
        }
        String date = item.path("DateString").asString("");
        return Optional.of(new XeroInvoiceDocument(
                invoices.get(0),
                item.path("Contact").path("Name").asString(""),
                date.length() < 10 ? invoices.get(0).dueDate() : LocalDate.parse(date.substring(0, 10)),
                text(item, "Reference"),
                text(item, "BrandingThemeID"),
                item.path("CurrencyCode").asString("NZD"),
                item.path("LineAmountTypes").asString("Exclusive"),
                lines));
    }

    static Optional<String> text(JsonNode node, String field) {
        String value = node.path(field).asString("");
        return value.isBlank() ? Optional.empty() : Optional.of(value);
    }

    static Optional<BigDecimal> number(JsonNode node, String field) {
        return node.hasNonNull(field)
                ? Optional.of(new BigDecimal(node.get(field).asString()))
                : Optional.empty();
    }

    /**
     * Xero's ids are UUIDs. An invoice made earlier with the local stand-in has another kind of id, which would
     * make Xero refuse the whole request. Package-private for the unit test.
     */
    static boolean isXeroId(String id) {
        return XERO_ID.matcher(id).matches();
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
            throw failure(e.getStatusCode(), e.getResponseHeaders(), true);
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
            throw failure(e.getStatusCode(), e.getResponseHeaders(), false);
        } catch (RestClientException e) {
            throw new XeroException(XeroException.UNAVAILABLE, true);
        }
    }

    private static void auth(org.springframework.http.HttpHeaders headers, String accessToken, String xeroTenantId) {
        headers.setBearerAuth(accessToken);
        headers.add("Xero-tenant-id", xeroTenantId);
        headers.add("Accept", "application/json");
    }

    private static XeroException failure(HttpStatusCode status, HttpHeaders headers, boolean tokenEndpoint) {
        int code = status.value();
        // 403: the connection lacks the scope, for example one made before the CRM recorded payments
        if (code == 401 || code == 403 || (tokenEndpoint && code == 400)) {
            return new XeroException(XeroException.AUTH, false);
        }
        if (code == 429) {
            return XeroException.rateLimited(
                    retryAfter(headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER)));
        }
        if (code >= 500 || code == 408) {
            return new XeroException(XeroException.UNAVAILABLE, true);
        }
        return new XeroException(XeroException.REJECTED, false);
    }

    /** Xero's Retry-After is a number of seconds. Package-private for the unit test. */
    static Optional<Duration> retryAfter(String header) {
        if (header == null || !header.strip().matches("\\d{1,6}")) {
            return Optional.empty();
        }
        return Optional.of(Duration.ofSeconds(Long.parseLong(header.strip())));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
