package nz.co.fernwork.crm.invoicing.invoice;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.InvoiceNotificationService;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.Access;
import nz.co.fernwork.crm.invoicing.provider.XeroClient;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;
import nz.co.fernwork.crm.invoicing.provider.XeroException;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.annotations.Recurring;
import org.jobrunr.scheduling.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Asks Xero about the open invoices of each connected business every hour and copies status, number, due date
 * and amounts (docs/adr/0009). An authorised invoice that is overdue tells its owner once, and so does one that is paid. Every hour one job
 * finds the businesses with open invoices; one job per business then does the work, carrying the tenant it
 * works for. Xero is called outside any transaction, in batches of 40 invoices. Safe to repeat.
 */
@Component
public class InvoiceSyncJob {

    private static final Logger LOG = LoggerFactory.getLogger(InvoiceSyncJob.class);

    /** How many invoices one job asks about; the rest follow with the next hour. */
    static final int BATCH_SIZE = 200;

    /** Xero's limit of ids in one request that keeps the address short enough. */
    static final int REQUEST_SIZE = 40;

    /** An invoice that is still being made after this long is made again. */
    static final java.time.Duration STUCK_AFTER = java.time.Duration.ofMinutes(15);

    /** A payment can be taken back in Xero, so a paid invoice is still followed for this long. */
    static final java.time.Duration FOLLOW_PAID_FOR = java.time.Duration.ofDays(60);

    private final JdbcClient jdbcClient;
    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final InvoiceRepository invoiceRepository;
    private final XeroConnectionService xeroConnectionService;
    private final CreateInvoiceJob createInvoiceJob;
    private final XeroClient xeroClient;
    private final TenantProfileService tenantProfileService;
    private final InvoiceNotificationService invoiceNotificationService;
    private final Clock clock;

    InvoiceSyncJob(
            JdbcClient jdbcClient,
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            InvoiceRepository invoiceRepository,
            XeroConnectionService xeroConnectionService,
            CreateInvoiceJob createInvoiceJob,
            XeroClient xeroClient,
            TenantProfileService tenantProfileService,
            InvoiceNotificationService invoiceNotificationService,
            Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.invoiceRepository = invoiceRepository;
        this.xeroConnectionService = xeroConnectionService;
        this.createInvoiceJob = createInvoiceJob;
        this.xeroClient = xeroClient;
        this.tenantProfileService = tenantProfileService;
        this.invoiceNotificationService = invoiceNotificationService;
        this.clock = clock;
    }

    /** Queues one job for every business that has open invoices and a working connection. */
    @Recurring(id = "xero-invoice-sync", cron = "0 * * * *")
    @Job(name = "Find the businesses with open invoices")
    public void queueTenantsWithOpenInvoices() {
        for (UUID tenantId : tenantsWithOpenInvoices()) {
            enqueue(tenantId);
        }
    }

    /** Queues the sync of one business now. */
    void enqueue(UUID tenantId) {
        jobScheduler.enqueue(() -> syncTenant(tenantId));
    }

    /** Copies what Xero knows about the open invoices of one business. */
    @Job(name = "Follow the open invoices of one business", retries = 0)
    public void syncTenant(UUID tenantId) {
        tenantTransactionRunner.inTenant(tenantId, () -> {
            LocalDate today = today();
            invoiceRepository.findOwnOverdue(today, Limit.of(BATCH_SIZE)).stream()
                    .filter(invoice -> invoice.overdueNoticeDue(today))
                    .forEach(this::tellOverdue);
            return null;
        });
        // Invoices whose job was lost or whose result could not be saved: make them again (safe, the invoice id is the
        // idempotency key)
        for (UUID stuck : tenantTransactionRunner.inTenant(
                tenantId,
                () -> invoiceRepository.findStuck(clock.instant().minus(STUCK_AFTER), Limit.of(BATCH_SIZE)).stream()
                        .map(Invoice::getId)
                        .toList())) {
            createInvoiceJob.enqueueNow(tenantId, stuck);
        }
        Map<UUID, String> open = tenantTransactionRunner.inTenant(tenantId, () -> {
            Map<UUID, String> ids = new HashMap<>();
            for (Invoice invoice :
                    invoiceRepository.findOpen(clock.instant().minus(FOLLOW_PAID_FOR), Limit.of(BATCH_SIZE))) {
                invoice.getXeroInvoiceId().ifPresent(xeroId -> ids.put(invoice.getId(), xeroId));
            }
            return ids;
        });
        if (open.isEmpty()) {
            return;
        }
        Access access = tenantTransactionRunner.inTenant(tenantId, xeroConnectionService::accessFor);
        if (access.kind() != Access.Kind.READY) {
            return;
        }
        var now = clock.instant();
        Map<String, XeroInvoice> fromXero = new HashMap<>();
        List<String> xeroIds = new ArrayList<>(open.values());
        try {
            for (int from = 0; from < xeroIds.size(); from += REQUEST_SIZE) {
                List<String> part = xeroIds.subList(from, Math.min(from + REQUEST_SIZE, xeroIds.size()));
                for (XeroInvoice invoice : xeroClient.getInvoices(access.token(), access.xeroTenantId(), part)) {
                    fromXero.put(invoice.id(), invoice);
                }
            }
        } catch (XeroException e) {
            LOG.warn("Xero invoices of tenant {} not copied (code {})", tenantId, e.code());
            if (e.authFailed()) {
                tenantTransactionRunner.inTenant(tenantId, () -> {
                    xeroConnectionService.dropAccessToken();
                    return null;
                });
            }
            return;
        }
        LocalDate today = tenantTransactionRunner.inTenant(tenantId, this::today);
        // One invoice per transaction: a clash with a job running at the same time loses one invoice, not the batch
        for (Map.Entry<UUID, String> entry : open.entrySet()) {
            XeroInvoice xero = fromXero.get(entry.getValue());
            try {
                tenantTransactionRunner.inTenant(tenantId, () -> {
                    invoiceRepository.findById(entry.getKey()).ifPresent(invoice -> {
                        if (xero == null) {
                            // Not known to the connected organisation: ask about it later than the others
                            invoice.markSyncAsked(now);
                            return;
                        }
                        if (invoice.syncedAfter(now)) {
                            // A member changed it after Xero was asked: that answer is newer
                            return;
                        }
                        if (invoice.applyFromXero(xero, now, today)) {
                            invoice.getProjectId()
                                    .ifPresent(projectId ->
                                            invoiceNotificationService.invoicePaid(invoice.getOwnerId(), projectId));
                        }
                        if (invoice.overdueNoticeDue(today)) {
                            tellOverdue(invoice);
                        }
                    });
                    return null;
                });
            } catch (RuntimeException e) {
                LOG.warn(
                        "Invoice {} not updated: {}",
                        entry.getKey(),
                        e.getClass().getSimpleName());
            }
        }
    }

    private void tellOverdue(Invoice invoice) {
        invoice.getProjectId()
                .ifPresent(projectId -> invoiceNotificationService.invoiceOverdue(invoice.getOwnerId(), projectId));
        invoice.markOverdueNotified(clock.instant());
    }

    private LocalDate today() {
        return LocalDate.now(
                clock.withZone(ZoneId.of(tenantProfileService.current().timeZone())));
    }

    /**
     * Reviewed exception (docs/architecture.md): plain SQL across all tenants, because the job has no tenant
     * yet. It reads tenant ids only; each tenant's rows are read later with the tenant condition.
     */
    List<UUID> tenantsWithOpenInvoices() {
        return jdbcClient.sql("""
                        select distinct i.tenant_id from invoices i
                        join xero_connections c on c.tenant_id = i.tenant_id
                             and c.deleted_at is null and c.status = 'ACTIVE'
                        where i.deleted_at is null and (
                              (i.status in ('DRAFT', 'SUBMITTED', 'AUTHORISED') and i.xero_invoice_id is not null)
                           or i.paid_at >= now() - interval '60 days'
                           or (i.status = 'CREATING' and i.updated_at < now() - interval '15 minutes'))
                        union
                        select i.tenant_id from invoices i
                        where i.deleted_at is null and i.source = 'CRM' and i.status = 'AUTHORISED'
                          and i.overdue_notified_at is null and i.due_date <= current_date
                        """).query(UUID.class).list();
    }
}
