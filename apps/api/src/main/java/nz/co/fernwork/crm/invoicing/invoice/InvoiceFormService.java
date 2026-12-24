package nz.co.fernwork.crm.invoicing.invoice;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.FormSettings;
import nz.co.fernwork.crm.invoicing.provider.XeroClient;
import nz.co.fernwork.crm.invoicing.provider.XeroException;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceDocument;
import nz.co.fernwork.crm.invoicing.provider.XeroInvoiceSettings;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;

/**
 * Reads from Xero what the invoice form and the invoice page show (docs/adr/0009, "The form"). The lists of an
 * organisation are kept in memory for ten minutes; the member can ask for them anew. Xero is called outside any
 * database transaction. Xero not answering is no failure here: the form then works with the CRM's defaults.
 */
@Service
class InvoiceFormService {

    static final Duration KEEP = Duration.ofMinutes(10);

    /** Why the lists of Xero are missing. */
    enum Problem {
        /** The connection was made before the CRM asked to read the settings, or was taken back. */
        RECONNECT_NEEDED,
        UNAVAILABLE
    }

    /** The lists, or why there are none. Both when Xero does not answer and older lists are used. */
    record Lists(FormSettings connection, Optional<XeroInvoiceSettings> settings, Optional<Problem> problem) {}

    /** The last answer: the lists, or empty when this connection may not read them. */
    private record Kept(
            String xeroTenantId, Instant connectedAt, Optional<XeroInvoiceSettings> settings, Instant readAt) {

        boolean isOf(FormSettings connection) {
            return xeroTenantId.equals(connection.xeroTenantId()) && connectedAt.equals(connection.connectedAt());
        }
    }

    private final XeroConnectionService xeroConnectionService;
    private final XeroRequests xeroRequests;
    private final XeroClient xeroClient;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final Map<UUID, Kept> kept = new ConcurrentHashMap<>();

    InvoiceFormService(
            XeroConnectionService xeroConnectionService,
            XeroRequests xeroRequests,
            XeroClient xeroClient,
            CurrentUser currentUser,
            Clock clock) {
        this.xeroConnectionService = xeroConnectionService;
        this.xeroRequests = xeroRequests;
        this.xeroClient = xeroClient;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** XERO_NOT_CONNECTED without a working connection. */
    Lists lists(boolean anew) {
        UUID tenantId = currentUser.requireMember().tenantId();
        FormSettings connection =
                xeroConnectionService.formSettings().orElseThrow(() -> new CrmException(ErrorCode.XERO_NOT_CONNECTED));
        Instant now = clock.instant();
        Optional<Kept> known = Optional.ofNullable(kept.get(tenantId)).filter(answer -> answer.isOf(connection));
        if (!anew
                && known.filter(answer -> answer.readAt().plus(KEEP).isAfter(now))
                        .isPresent()) {
            return lists(connection, known.get().settings());
        }
        try {
            return keep(
                    tenantId,
                    connection,
                    Optional.of(xeroRequests.call(
                            access -> xeroClient.getInvoiceSettings(access.token(), access.xeroTenantId()))),
                    now);
        } catch (XeroException e) {
            if (!e.retryable()) {
                // Remembered too, so a connection without the right to read is not tried on every request
                return keep(tenantId, connection, Optional.empty(), now);
            }
            return new Lists(connection, known.flatMap(Kept::settings), Optional.of(Problem.UNAVAILABLE));
        }
    }

    private Lists keep(UUID tenantId, FormSettings connection, Optional<XeroInvoiceSettings> settings, Instant readAt) {
        kept.put(tenantId, new Kept(connection.xeroTenantId(), connection.connectedAt(), settings, readAt));
        return lists(connection, settings);
    }

    private static Lists lists(FormSettings connection, Optional<XeroInvoiceSettings> settings) {
        return new Lists(
                connection, settings, settings.isPresent() ? Optional.empty() : Optional.of(Problem.RECONNECT_NEEDED));
    }

    /** The invoice as Xero has it now; empty when Xero cannot be asked or does not know it. */
    Optional<XeroInvoiceDocument> document(String xeroInvoiceId) {
        try {
            return xeroRequests.call(
                    access -> xeroClient.getInvoice(access.token(), access.xeroTenantId(), xeroInvoiceId));
        } catch (XeroException e) {
            return Optional.empty();
        }
    }
}
