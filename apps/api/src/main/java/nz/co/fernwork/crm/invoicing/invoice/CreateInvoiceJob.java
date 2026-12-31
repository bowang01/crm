package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.Access;
import nz.co.fernwork.crm.invoicing.provider.XeroClient;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.DraftLine;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.DraftTracking;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.InvoiceDraft;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;
import nz.co.fernwork.crm.invoicing.provider.XeroException;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.scheduling.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Makes one invoice in Xero (docs/adr/0009). The job carries the tenant it works for. Xero is called outside any
 * database transaction, with the invoice's id as the idempotency key, so a try after a timeout cannot make a
 * second invoice. The customer becomes a Xero contact the first time. Trouble that may pass is tried again
 * after a minute, then after two; a refused request, or the third try, fails the invoice with a code. Logs
 * hold only ids and codes, never a name, an address or an amount.
 */
@Component
public class CreateInvoiceJob {

    private static final Logger LOG = LoggerFactory.getLogger(CreateInvoiceJob.class);

    /** Tries before an invoice fails for trouble that may pass. */
    static final int MAX_ATTEMPTS = 3;

    static final String RECONNECT_NEEDED = "RECONNECT_NEEDED";

    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final InvoiceRepository invoiceRepository;
    private final XeroContactRepository xeroContactRepository;
    private final XeroConnectionService xeroConnectionService;
    private final XeroClient xeroClient;
    private final TenantProfileService tenantProfileService;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    CreateInvoiceJob(
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            InvoiceRepository invoiceRepository,
            XeroContactRepository xeroContactRepository,
            XeroConnectionService xeroConnectionService,
            XeroClient xeroClient,
            TenantProfileService tenantProfileService,
            JsonMapper jsonMapper,
            Clock clock) {
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.invoiceRepository = invoiceRepository;
        this.xeroContactRepository = xeroContactRepository;
        this.xeroConnectionService = xeroConnectionService;
        this.xeroClient = xeroClient;
        this.tenantProfileService = tenantProfileService;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /** Queues the job when the transaction that saved the invoice commits, so the job finds the row. */
    void enqueueAfterCommit(UUID tenantId, UUID invoiceId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            jobScheduler.enqueue(() -> create(tenantId, invoiceId, 1));
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                jobScheduler.enqueue(() -> create(tenantId, invoiceId, 1));
            }
        });
    }

    /** Queues the job at once; for an invoice that has waited too long (InvoiceSyncJob). */
    void enqueueNow(UUID tenantId, UUID invoiceId) {
        jobScheduler.enqueue(() -> create(tenantId, invoiceId, 1));
    }

    /** What the job needs of the waiting invoice. */
    private record Pending(
            UUID customerId,
            LocalDate issueDate,
            LocalDate dueDate,
            BigDecimal gstRate,
            String linesJson,
            String contactJson,
            String currency,
            Optional<String> reference,
            Optional<String> brandingThemeId,
            InvoiceTaxMode taxMode,
            boolean approve) {}

    /** One try of making one invoice of one tenant. Safe to repeat: only a waiting invoice is made. */
    @Job(name = "Make one invoice in Xero", retries = 0)
    public void create(UUID tenantId, UUID invoiceId, int attempt) {
        Optional<Pending> found = tenantTransactionRunner.inTenant(
                tenantId,
                () -> invoiceRepository
                        .findById(invoiceId)
                        .filter(invoice -> invoice.getStatus() == InvoiceStatus.CREATING)
                        .map(invoice -> new Pending(
                                invoice.getCustomerId().orElseThrow(),
                                invoice.getIssueDate(),
                                invoice.getDueDate(),
                                invoice.getGstRate(),
                                invoice.getLines(),
                                invoice.getContact(),
                                tenantProfileService.current().currency(),
                                invoice.getReference(),
                                invoice.getBrandingThemeId(),
                                invoice.getTaxMode(),
                                invoice.isApprove())));
        if (found.isEmpty()) {
            return;
        }
        Pending pending = found.get();
        try {
            Access access = tenantTransactionRunner.inTenant(tenantId, xeroConnectionService::accessFor);
            if (access.kind() != Access.Kind.READY) {
                fail(
                        tenantId,
                        invoiceId,
                        access.kind() == Access.Kind.NEEDS_RECONNECT ? RECONNECT_NEEDED : "NOT_CONNECTED");
                return;
            }
            String contactId = contactId(tenantId, pending, access);
            XeroInvoice made = xeroClient.createInvoice(
                    access.token(),
                    access.xeroTenantId(),
                    new InvoiceDraft(
                            contactId,
                            pending.issueDate(),
                            pending.dueDate(),
                            pending.currency(),
                            pending.reference(),
                            pending.brandingThemeId(),
                            pending.taxMode().xeroName(),
                            pending.approve(),
                            draftLines(pending, access.salesAccountCode())),
                    invoiceId.toString());
            // Xero has made the invoice. If saving that fails the invoice must not be marked FAILED (a retry
            // could make a second one): it stays CREATING and InvoiceSyncJob queues it again, and Xero
            // answers the same idempotency key with the same invoice
            try {
                tenantTransactionRunner.inTenant(tenantId, () -> {
                    LocalDate today = LocalDate.now(clock.withZone(
                            java.time.ZoneId.of(tenantProfileService.current().timeZone())));
                    invoiceRepository
                            .findById(invoiceId)
                            .ifPresent(invoice -> invoice.markCreated(made, clock.instant(), today));
                    return null;
                });
            } catch (RuntimeException saveFailed) {
                LOG.error(
                        "Invoice {} was made in Xero but could not be saved: {}",
                        invoiceId,
                        saveFailed.getClass().getSimpleName());
            }
        } catch (XeroException e) {
            if (e.authFailed()) {
                // A token that looked good was refused: forget it so the next try refreshes. Only a refused
                // refresh marks the connection (XeroConnectionService.accessFor)
                tenantTransactionRunner.inTenant(tenantId, () -> {
                    xeroConnectionService.dropAccessToken();
                    return null;
                });
                retryOrFail(tenantId, invoiceId, attempt, RECONNECT_NEEDED, true);
            } else {
                // A rate limit is shown on the invoice like any other pause of Xero. Its Retry-After is not used:
                // the job's own waits (1 and 2 minutes) outlast Xero's minute limit; after a daily limit the
                // invoice fails like after any pause that lasts
                String code = e.rateLimited() ? XeroException.UNAVAILABLE : e.code();
                retryOrFail(tenantId, invoiceId, attempt, code, e.retryable());
            }
        } catch (RuntimeException unexpected) {
            LOG.error(
                    "Invoice {} could not be made: {}",
                    invoiceId,
                    unexpected.getClass().getSimpleName());
            fail(tenantId, invoiceId, "INTERNAL_ERROR");
        }
    }

    private void retryOrFail(UUID tenantId, UUID invoiceId, int attempt, String code, boolean retryable) {
        if (retryable && attempt < MAX_ATTEMPTS) {
            int next = attempt + 1;
            LOG.warn("Invoice {} not made (code {}), try {} follows", invoiceId, code, next);
            jobScheduler.schedule(
                    clock.instant().plus(Duration.ofMinutes(attempt)), () -> create(tenantId, invoiceId, next));
            return;
        }
        fail(tenantId, invoiceId, code);
    }

    private void fail(UUID tenantId, UUID invoiceId, String code) {
        LOG.warn("Invoice {} failed (code {})", invoiceId, code);
        tenantTransactionRunner.inTenant(tenantId, () -> {
            invoiceRepository.findById(invoiceId).ifPresent(invoice -> invoice.markFailed(code));
            return null;
        });
    }

    /** The Xero contact of the customer: the saved one, else one found by email, else a new one. */
    private String contactId(UUID tenantId, Pending pending, Access access) {
        Optional<String> saved = tenantTransactionRunner.inTenant(
                tenantId,
                () -> xeroContactRepository
                        .findByCustomer(pending.customerId(), access.xeroTenantId())
                        .map(XeroContact::getXeroContactId));
        if (saved.isPresent()) {
            return saved.get();
        }
        JsonNode contact = jsonMapper.readTree(pending.contactJson());
        String name = contact.path("name").asString("");
        Optional<String> email = text(contact, "email");
        Optional<String> phone = text(contact, "phone");
        String contactId = null;
        if (email.isPresent()) {
            contactId = xeroClient
                    .findContactByEmail(access.token(), access.xeroTenantId(), email.get())
                    .orElse(null);
        }
        if (contactId == null) {
            try {
                contactId = xeroClient.createContact(access.token(), access.xeroTenantId(), name, email, phone);
            } catch (XeroException e) {
                if (!XeroException.REJECTED.equals(e.code())) {
                    throw e;
                }
                // Xero keeps contact names unique: tell this customer apart from the one with the same name
                contactId = xeroClient.createContact(
                        access.token(),
                        access.xeroTenantId(),
                        name + " [" + pending.customerId().toString().substring(0, 8) + "]",
                        email,
                        phone);
            }
        }
        String id = contactId;
        try {
            return tenantTransactionRunner.inTenant(
                    tenantId,
                    () -> xeroContactRepository
                            .findByCustomer(pending.customerId(), access.xeroTenantId())
                            .map(XeroContact::getXeroContactId)
                            .orElseGet(() -> {
                                xeroContactRepository.save(
                                        new XeroContact(pending.customerId(), access.xeroTenantId(), id));
                                xeroContactRepository.flush();
                                return id;
                            }));
        } catch (DataIntegrityViolationException another) {
            // Another invoice of the same customer saved its contact first: use that one
            return tenantTransactionRunner
                    .inTenant(
                            tenantId,
                            () -> xeroContactRepository
                                    .findByCustomer(pending.customerId(), access.xeroTenantId())
                                    .map(XeroContact::getXeroContactId))
                    .orElse(id);
        }
    }

    private List<DraftLine> draftLines(Pending pending, String defaultAccountCode) {
        return List.of(jsonMapper.readValue(pending.linesJson(), InvoiceLine[].class)).stream()
                .map(line -> line.withDefaults(defaultAccountCode, pending.gstRate(), pending.taxMode()))
                .map(line -> new DraftLine(
                        line.itemCode(),
                        line.description(),
                        line.quantity(),
                        line.unitPrice(),
                        line.discountPercent(),
                        line.accountCode().orElse(defaultAccountCode),
                        line.taxType(),
                        line.tracking().stream()
                                .map(tracking -> new DraftTracking(
                                        tracking.categoryId(),
                                        tracking.category(),
                                        tracking.optionId(),
                                        tracking.option()))
                                .toList()))
                .toList();
    }

    private static Optional<String> text(JsonNode node, String field) {
        return node.path(field).isString() && !node.get(field).asString().isBlank()
                ? Optional.of(node.get(field).asString())
                : Optional.empty();
    }
}
