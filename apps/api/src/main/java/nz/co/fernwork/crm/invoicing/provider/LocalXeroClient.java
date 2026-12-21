package nz.co.fernwork.crm.invoicing.provider;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Used on a development machine when no Xero app is configured. Nothing leaves the machine: it remembers
 * contacts and invoices in memory (lost on restart) and logs only ids. A new invoice is a DRAFT; the next
 * time it is asked about it is AUTHORISED, as if the business had approved it in Xero.
 */
public class LocalXeroClient implements XeroClient {

    private static final Logger LOG = LoggerFactory.getLogger(LocalXeroClient.class);

    /** The "code" the local consent step sends back. */
    public static final String LOCAL_CODE = "local";

    private final Map<String, XeroInvoice> byIdempotencyKey = new ConcurrentHashMap<>();
    private final Map<String, XeroInvoice> invoices = new ConcurrentHashMap<>();
    private final Map<String, String> contactsByEmail = new ConcurrentHashMap<>();
    private int counter;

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
        BigDecimal subtotal = draft.lines().stream()
                .map(line -> line.quantity().multiply(line.unitPrice()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal tax = "NONE".equals(draft.taxType())
                ? BigDecimal.ZERO.setScale(2)
                : subtotal.multiply(new BigDecimal("0.15")).setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal total = subtotal.add(tax);
        counter++;
        XeroInvoice invoice = new XeroInvoice(
                "li-" + UUID.randomUUID(),
                Optional.of("INV-" + String.format("%04d", counter)),
                "DRAFT",
                draft.dueDate(),
                subtotal,
                tax,
                total,
                total,
                BigDecimal.ZERO.setScale(2));
        byIdempotencyKey.put(idempotencyKey, invoice);
        invoices.put(invoice.id(), invoice);
        LOG.info("Local Xero: invoice {} created", invoice.id());
        return invoice;
    }

    @Override
    public synchronized List<XeroInvoice> getInvoices(String accessToken, String xeroTenantId, List<String> ids) {
        List<XeroInvoice> found = new ArrayList<>();
        for (String id : ids) {
            XeroInvoice invoice = invoices.get(id);
            if (invoice != null) {
                if ("DRAFT".equals(invoice.status())) {
                    invoice = new XeroInvoice(
                            invoice.id(),
                            invoice.number(),
                            "AUTHORISED",
                            invoice.dueDate(),
                            invoice.subtotal(),
                            invoice.tax(),
                            invoice.total(),
                            invoice.amountDue(),
                            invoice.amountPaid());
                    invoices.put(id, invoice);
                }
                found.add(invoice);
            }
        }
        return found;
    }
}
