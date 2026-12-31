package nz.co.fernwork.crm.invoicing.invoice;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import nz.co.fernwork.crm.invoicing.connection.XeroOrganisationLookup;
import nz.co.fernwork.crm.invoicing.provider.XeroWebhookKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Xero's webhook for invoice events (docs/adr/0015). A delivery must carry a valid signature of the webhook key,
 * which is also how Xero's "intent to receive" check is answered. An event only names the organisation and the
 * invoice; for each business that connected the organisation a sync is queued for the end of the minute, so a
 * burst of events leads to one sync. Nothing is stored here, and the answer is quick, as Xero wants.
 */
@Service
class XeroWebhookService {

    private static final Logger LOG = LoggerFactory.getLogger(XeroWebhookService.class);

    /** More events in one delivery than this are ignored; the hourly sync catches what they said. */
    static final int MAX_EVENTS = 1000;

    private static final Pattern XERO_ID = Pattern.compile("(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");

    private final XeroWebhookKey webhookKey;
    private final XeroOrganisationLookup organisationLookup;
    private final InvoiceSyncJob invoiceSyncJob;
    private final JsonMapper jsonMapper;

    XeroWebhookService(
            XeroWebhookKey webhookKey,
            XeroOrganisationLookup organisationLookup,
            InvoiceSyncJob invoiceSyncJob,
            JsonMapper jsonMapper) {
        this.webhookKey = webhookKey;
        this.organisationLookup = organisationLookup;
        this.invoiceSyncJob = invoiceSyncJob;
        this.jsonMapper = jsonMapper;
    }

    /** A delivery. False when it is not signed with the webhook key: Xero wants 401 then. */
    boolean receive(byte[] body, Optional<String> signature) {
        if (webhookKey.key().isEmpty() || !XeroSignature.valid(webhookKey.key().get(), body, signature)) {
            return false;
        }
        JsonNode root;
        try {
            root = jsonMapper.readTree(body);
        } catch (JacksonException e) {
            // Signed, so it is Xero's; an error answer would only make Xero send it again
            LOG.warn("Xero delivery is not JSON; ignored");
            return true;
        }
        for (String organisation : organisationsWithInvoiceEvents(root)) {
            for (UUID tenantId : organisationLookup.findTenants(organisation)) {
                invoiceSyncJob.enqueueSoon(tenantId);
            }
        }
        return true;
    }

    /**
     * The organisations named by the invoice events of a delivery, each once. The intent-to-receive check has no
     * events. Package-private for the unit test.
     */
    static Set<String> organisationsWithInvoiceEvents(JsonNode root) {
        Set<String> organisations = new LinkedHashSet<>();
        int seen = 0;
        for (JsonNode event : root.path("events")) {
            if (++seen > MAX_EVENTS) {
                LOG.warn("Xero delivery has more than {} events; the rest are ignored", MAX_EVENTS);
                break;
            }
            if (!"INVOICE".equals(event.path("eventCategory").asString(""))) {
                continue;
            }
            String organisation = event.path("tenantId").asString("").strip();
            if (XERO_ID.matcher(organisation).matches()) {
                organisations.add(organisation);
            }
        }
        return organisations;
    }
}
