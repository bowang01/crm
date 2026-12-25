package nz.co.fernwork.crm.invoicing.provider;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.Account;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.BrandingTheme;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.Item;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.PaymentAccount;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.TaxRate;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.TrackingCategory;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings.TrackingOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Used on a development machine when no Xero app is configured. Nothing leaves the machine: it remembers
 * contacts and invoices in memory (lost on restart) and logs only ids.
 */
public class LocalXeroClient implements XeroClient {

    private static final Logger LOG = LoggerFactory.getLogger(LocalXeroClient.class);

    private static final String GST = "OUTPUT2";
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** The "code" the local consent step sends back. */
    public static final String LOCAL_CODE = "local";

    private final Map<String, XeroInvoice> byIdempotencyKey = new ConcurrentHashMap<>();
    private final Map<String, XeroInvoice> invoices = new ConcurrentHashMap<>();
    private final Map<String, String> contactsByEmail = new ConcurrentHashMap<>();
    private final Set<String> payments = ConcurrentHashMap.newKeySet();
    private final Map<String, InvoiceDraft> drafts = new ConcurrentHashMap<>();
    /** When each invoice last changed, for the incremental sync. */
    private final Map<String, Instant> changedAt = new ConcurrentHashMap<>();

    private int counter;

    @Override
    public XeroInvoiceSettings getInvoiceSettings(String accessToken, String xeroTenantId) {
        return new XeroInvoiceSettings(
                List.of(new BrandingTheme("local-theme", "Standard")),
                List.of(
                        new Account("200", "Sales", Optional.of(GST)),
                        new Account("260", "Other Revenue", Optional.of(GST))),
                List.of(
                        new TaxRate(GST, "15% GST on Income", new BigDecimal("15")),
                        new TaxRate("NONE", "No GST", BigDecimal.ZERO)),
                List.of(new Item(
                        "LABOUR",
                        "Labour",
                        Optional.of("Labour per hour"),
                        Optional.of(new BigDecimal("95.00")),
                        Optional.of("200"),
                        Optional.of(GST))),
                List.of(new TrackingCategory(
                        "local-region",
                        "Region",
                        List.of(
                                new TrackingOption("local-north", "North"),
                                new TrackingOption("local-south", "South")))),
                List.of(new PaymentAccount("local-bank", "Business account")));
    }

    @Override
    public Optional<XeroInvoiceDocument> getInvoice(String accessToken, String xeroTenantId, String invoiceId) {
        XeroInvoice invoice = invoices.get(invoiceId);
        InvoiceDraft draft = drafts.get(invoiceId);
        if (invoice == null || draft == null) {
            return Optional.empty();
        }
        return Optional.of(new XeroInvoiceDocument(
                invoice,
                "Local contact",
                draft.date(),
                draft.reference(),
                draft.brandingThemeId(),
                draft.currency(),
                draft.lineAmountTypes(),
                draft.lines().stream()
                        .map(line -> new XeroInvoiceDocument.Line(
                                line.itemCode(),
                                line.description(),
                                Optional.of(line.quantity()),
                                Optional.of(line.unitPrice()),
                                line.discountPercent(),
                                Optional.of(line.accountCode()),
                                line.taxType(),
                                tax(line, draft.lineAmountTypes()),
                                amount(line),
                                line.tracking().stream()
                                        .map(tracking -> new XeroInvoiceDocument.Tracking(
                                                tracking.category(), tracking.option()))
                                        .toList()))
                        .toList()));
    }

    private static BigDecimal amount(DraftLine line) {
        return line.quantity()
                .multiply(line.unitPrice())
                .multiply(HUNDRED.subtract(line.discountPercent()))
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal tax(DraftLine line, String lineAmountTypes) {
        if (!line.taxType().equals(Optional.of(GST))) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal amount = amount(line);
        return "Inclusive".equals(lineAmountTypes)
                ? amount.subtract(amount.divide(new BigDecimal("1.15"), 2, RoundingMode.HALF_UP))
                : amount.multiply(new BigDecimal("0.15")).setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public boolean local() {
        return true;
    }

    @Override
    public String authorizationUrl(String redirectUri, String state) {
        return redirectUri + "?code=" + LOCAL_CODE + "&state=" + state;
    }

    @Override
    public XeroTokens exchangeCode(String code, String redirectUri) {
        if (!LOCAL_CODE.equals(code)) {
            throw new XeroException(XeroException.AUTH, false);
        }
        return new XeroTokens(
                "local-refresh", "local-access", 1800, Optional.of(new Organisation("local-organisation", "Demo Ltd")));
    }

    @Override
    public XeroTokens refresh(String refreshToken) {
        return new XeroTokens("local-refresh", "local-access", 1800, Optional.empty());
    }

    @Override
    public Optional<String> findContactByEmail(String accessToken, String xeroTenantId, String email) {
        return Optional.ofNullable(contactsByEmail.get(email.toLowerCase()));
    }

    @Override
    public String createContact(
            String accessToken, String xeroTenantId, String name, Optional<String> email, Optional<String> phone) {
        String id = "lc-" + UUID.randomUUID();
        email.ifPresent(address -> contactsByEmail.put(address.toLowerCase(), id));
        LOG.info("Local Xero: contact {} created", id);
        return id;
    }

    @Override
    public synchronized XeroInvoice createInvoice(
            String accessToken, String xeroTenantId, InvoiceDraft draft, String idempotencyKey) {
        XeroInvoice existing = byIdempotencyKey.get(idempotencyKey);
        if (existing != null) {
            return existing;
        }
        BigDecimal sum = draft.lines().stream()
                .map(LocalXeroClient::amount)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        BigDecimal tax = draft.lines().stream()
                .map(line -> tax(line, draft.lineAmountTypes()))
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        BigDecimal subtotal = "Inclusive".equals(draft.lineAmountTypes()) ? sum.subtract(tax) : sum;
        BigDecimal total = subtotal.add(tax);
        counter++;
        XeroInvoice invoice = new XeroInvoice(
                "li-" + UUID.randomUUID(),
                Optional.of("INV-" + String.format("%04d", counter)),
                draft.status(),
                draft.dueDate(),
                subtotal,
                tax,
                total,
                total,
                BigDecimal.ZERO.setScale(2));
        byIdempotencyKey.put(idempotencyKey, invoice);
        invoices.put(invoice.id(), invoice);
        drafts.put(invoice.id(), draft);
        changedAt.put(invoice.id(), Instant.now());
        LOG.info("Local Xero: invoice {} created", invoice.id());
        return invoice;
    }

    @Override
    public synchronized void changeInvoiceStatus(
            String accessToken, String xeroTenantId, String invoiceId, String status) {
        if (invoices.computeIfPresent(invoiceId, (id, invoice) -> invoice.withStatus(status)) == null) {
            throw new XeroException(XeroException.REJECTED, false);
        }
        changedAt.put(invoiceId, Instant.now());
    }

    @Override
    public synchronized void recordPayment(
            String accessToken, String xeroTenantId, PaymentDraft payment, String idempotencyKey) {
        XeroInvoice invoice = invoices.get(payment.invoiceId());
        if (invoice == null || payment.amount().compareTo(invoice.amountDue()) > 0) {
            throw new XeroException(XeroException.REJECTED, false);
        }
        if (payments.add(idempotencyKey)) {
            invoices.put(invoice.id(), invoice.withPayment(payment.amount()));
            changedAt.put(invoice.id(), Instant.now());
        }
    }

    @Override
    public synchronized List<XeroInvoice> getInvoices(String accessToken, String xeroTenantId, List<String> ids) {
        List<XeroInvoice> found = new ArrayList<>();
        for (String id : ids) {
            XeroInvoice invoice = invoices.get(id);
            if (invoice != null) {
                found.add(invoice);
            }
        }
        return found;
    }

    @Override
    public synchronized ChangedInvoices getChangedInvoices(
            String accessToken, String xeroTenantId, Instant since, int page) {
        List<XeroInvoice> changed = changedAt.entrySet().stream()
                .filter(entry -> entry.getValue().isAfter(since))
                .sorted(Map.Entry.comparingByValue(Comparator.naturalOrder()))
                .map(entry -> invoices.get(entry.getKey()))
                .toList();
        int from = Math.min((page - 1) * CHANGED_PAGE_SIZE, changed.size());
        int to = Math.min(from + CHANGED_PAGE_SIZE, changed.size());
        return new ChangedInvoices(changed.subList(from, to), to < changed.size());
    }
}
