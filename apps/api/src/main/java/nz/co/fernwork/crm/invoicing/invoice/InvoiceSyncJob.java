package nz.co.fernwork.crm.invoicing.invoice;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.Access;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.SyncState;
import nz.co.fernwork.crm.invoicing.provider.XeroClient;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.ChangedInvoices;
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
 * Copies what Xero knows about the invoices of each connected business: status, number, due date and amounts
 * (docs/adr/0009, 0015). Every hour one job finds the businesses to follow; one job per business then does the
 * work, carrying the tenant it works for. Xero is called outside any transaction. Safe to repeat.
 *
 * <p>With a cursor, a sync asks only for the invoices this app made that changed since the cursor. Once a day,
 * and without a cursor, it also follows the open invoices by id, for the changes Xero's modified time misses. The
 * cursor moves only when a sync succeeded. A failed one is tried again by kind (rate limit, Xero unavailable), and
 * the members who manage settings are told once when syncing keeps failing.
 *
 * <p>The webhook, a member's "sync now" and the retries only sync; telling owners about overdue invoices and making
 * stuck invoices again stay with the hourly sync. Jobs that would repeat one another carry the same id, and
 * JobRunr ignores a job whose id it already has.
 */
@Component
public class InvoiceSyncJob {

    private static final Logger LOG = LoggerFactory.getLogger(InvoiceSyncJob.class);

    /** How many invoices one pass by id asks about; the rest follow with the next sync. */
    static final int BATCH_SIZE = 200;

    /** How many batches one pass by id asks about at most; the least recently asked come first next time. */
    static final int MAX_BATCHES = 5;

    /** Xero's limit of ids in one request that keeps the address short enough. */
    static final int REQUEST_SIZE = 40;

    /** The most pages of changed invoices one sync reads; more wait for the next sync. */
    static final int MAX_CHANGED_PAGES = 10;

    /** The incremental request goes back this much before the cursor, for changes made while the last sync ran. */
    static final Duration OVERLAP = Duration.ofMinutes(5);

    /** An invoice that is still being made after this long is made again. */
    static final Duration STUCK_AFTER = Duration.ofMinutes(15);

    /** A payment can be taken back in Xero, so a paid invoice is still followed for this long. */
    static final Duration FOLLOW_PAID_FOR = Duration.ofDays(60);

    /** How long to wait after a 429 without Retry-After. */
    static final Duration DEFAULT_RATE_LIMIT_WAIT = Duration.ofMinutes(1);

    /** A rate limit longer than this is left to the hourly sync instead of a retry of its own. */
    static final Duration LONGEST_RETRY_WAIT = Duration.ofHours(1);

    private final JdbcClient jdbcClient;
    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final InvoiceRepository invoiceRepository;
    private final XeroConnectionService xeroConnectionService;
    private final CreateInvoiceJob createInvoiceJob;
    private final XeroClient xeroClient;
    private final XeroInvoiceCopier xeroInvoiceCopier;
    private final TenantProfileService tenantProfileService;
    private final Clock clock;

    InvoiceSyncJob(
            JdbcClient jdbcClient,
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            InvoiceRepository invoiceRepository,
            XeroConnectionService xeroConnectionService,
            CreateInvoiceJob createInvoiceJob,
            XeroClient xeroClient,
            XeroInvoiceCopier xeroInvoiceCopier,
            TenantProfileService tenantProfileService,
            Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.invoiceRepository = invoiceRepository;
        this.xeroConnectionService = xeroConnectionService;
        this.createInvoiceJob = createInvoiceJob;
        this.xeroClient = xeroClient;
        this.xeroInvoiceCopier = xeroInvoiceCopier;
        this.tenantProfileService = tenantProfileService;
        this.clock = clock;
    }

    /** Queues one job for every business that has invoices to follow and a working connection. */
    @Recurring(id = "xero-invoice-sync", cron = "0 * * * *")
    @Job(name = "Find the businesses with invoices to follow in Xero")
    public void queueTenantsWithOpenInvoices() {
        for (UUID tenantId : tenantsWithOpenInvoices()) {
            enqueue(tenantId);
        }
    }

    /** Queues the hourly sync of one business. */
    void enqueue(UUID tenantId) {
        jobScheduler.enqueue(() -> syncTenant(tenantId));
    }

    /** A member's "sync now": at once, and once a minute however often it is clicked. */
    void enqueueForMember(UUID tenantId) {
        jobScheduler.enqueue(minuteJobId("xero-sync-now", tenantId, clock.instant()), () -> syncInvoices(tenantId));
    }

    /** An admin's full resync, recorded on the connection already: at once, and once a minute. */
    void enqueueFullSync(UUID tenantId) {
        jobScheduler.enqueue(minuteJobId("xero-full-sync", tenantId, clock.instant()), () -> syncInvoices(tenantId));
    }

    /**
     * Queues the sync of one business for the end of the current minute, once (the webhook). Every event of that
     * minute gives the same job id, and JobRunr ignores a job whose id it already has, so a burst of events leads
     * to one sync.
     */
    void enqueueSoon(UUID tenantId) {
        Instant now = clock.instant();
        jobScheduler.schedule(burstJobId(tenantId, now), burstEnds(now), () -> syncInvoices(tenantId));
    }

    /** The hourly work for one business: overdue notices and stuck invoices, then what Xero knows. */
    @Job(name = "Follow the invoices of one business in Xero", retries = 0)
    public void syncTenant(UUID tenantId) {
        tellOverdueOwnInvoices(tenantId);
        remakeStuckInvoices(tenantId);
        sync(tenantId, 1);
    }

    /** Copies what Xero knows about the invoices of one business (the webhook, "sync now", a full resync). */
    @Job(name = "Copy the invoices of one business from Xero", retries = 0)
    public void syncInvoices(UUID tenantId) {
        sync(tenantId, 1);
    }

    /** The same, tried again after a failure; attempt counts the tries for trouble that may pass. */
    @Job(name = "Follow the invoices of one business in Xero again", retries = 0)
    public void retrySync(UUID tenantId, int attempt) {
        sync(tenantId, attempt);
    }

    private void sync(UUID tenantId, int attempt) {
        Optional<SyncState> found = tenantTransactionRunner.inTenant(tenantId, xeroConnectionService::syncState);
        if (found.isEmpty()) {
            return;
        }
        if (found.get().paused()) {
            // Xero asked to wait: nothing is asked meanwhile, but trouble that lasts is still told
            tenantTransactionRunner.inTenant(tenantId, () -> {
                xeroConnectionService.tellIfSyncFailingLong();
                return null;
            });
            return;
        }
        SyncState state = found.get();
        Instant startedAt = clock.instant();
        try {
            Access access = tenantTransactionRunner.inTenant(tenantId, xeroConnectionService::accessFor);
            if (access.kind() == Access.Kind.NOT_CONNECTED) {
                return;
            }
            if (access.kind() == Access.Kind.NEEDS_RECONNECT) {
                failed(tenantId, XeroConnectionService.RECONNECT_NEEDED, Optional.empty());
                return;
            }
            LocalDate today = tenantTransactionRunner.inTenant(tenantId, this::today);
            Followed changes = Followed.NOT_RUN;
            if (state.cursor().isPresent()) {
                changes = followChanged(tenantId, access, state.cursor().get(), startedAt, today);
            }
            // Too many changes to read: the open invoices are asked about by id instead
            boolean byIdDue = state.fullSyncDue() || (changes.ran() && !changes.allRead());
            Followed byId = byIdDue ? followOpenById(tenantId, access, startedAt, today) : Followed.NOT_RUN;
            Outcome outcome = outcome(changes, byId);
            tenantTransactionRunner.inTenant(tenantId, () -> {
                xeroConnectionService.recordSyncSuccess(startedAt, outcome.cursorMoves(), outcome.fullPassDone());
                return null;
            });
        } catch (XeroException e) {
            LOG.warn("Xero invoices of tenant {} not copied (code {}, attempt {})", tenantId, e.code(), attempt);
            handleFailure(tenantId, attempt, e);
        }
    }

    /** What one way of asking Xero did in a sync: whether it ran, read every answer and copied every invoice. */
    record Followed(boolean ran, boolean allRead, boolean allCopied) {
        static final Followed NOT_RUN = new Followed(false, false, false);
    }

    /** What a successful sync records on the connection (XeroConnection.recordSyncSuccess). */
    record Outcome(boolean cursorMoves, boolean fullPassDone) {}

    /**
     * The cursor moves when every change since it was read and copied; an invoice that failed is fetched again
     * with the next sync. When the changes were too many, or there was no cursor, a pass by id is what moves it:
     * the open invoices it did not reach are the least recently asked and come first next time. A pass by id counts
     * as the daily one. Package-private for the unit test.
     */
    static Outcome outcome(Followed changes, Followed byId) {
        boolean cursorMoves = changes.ran() && changes.allRead() ? changes.allCopied() : byId.ran();
        return new Outcome(cursorMoves, byId.ran());
    }

    /** Copies the invoices this app made that changed since the cursor, less the overlap. */
    private Followed followChanged(UUID tenantId, Access access, Instant cursor, Instant askedAt, LocalDate today) {
        Instant since = changedSince(cursor);
        List<XeroInvoice> changed = new ArrayList<>();
        boolean more = true;
        for (int page = 1; more && page <= MAX_CHANGED_PAGES; page++) {
            ChangedInvoices answer = xeroClient.getChangedInvoices(access.token(), access.xeroTenantId(), since, page);
            changed.addAll(answer.invoices());
            more = answer.more();
        }
        if (more) {
            LOG.warn("Tenant {} has more changed Xero invoices than one sync reads: asking by id", tenantId);
        }
        Map<String, XeroInvoice> byXeroId = new HashMap<>();
        changed.forEach(invoice -> byXeroId.put(invoice.id(), invoice));
        boolean allCopied = true;
        if (!byXeroId.isEmpty()) {
            List<UUID> ours = tenantTransactionRunner.inTenant(
                    tenantId,
                    () -> invoiceRepository.findByXeroIds(byXeroId.keySet()).stream()
                            .map(Invoice::getId)
                            .toList());
            for (UUID invoiceId : ours) {
                allCopied &= copy(tenantId, invoiceId, byXeroId::get, askedAt, today);
            }
        }
        return new Followed(true, !more, allCopied);
    }

    /**
     * Asks about the open invoices by id, those asked about longest ago first, in up to {@link #MAX_BATCHES}
     * batches. A business with more open invoices gets the rest with the next pass.
     */
    private Followed followOpenById(UUID tenantId, Access access, Instant askedAt, LocalDate today) {
        Set<UUID> asked = new HashSet<>();
        boolean allCopied = true;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            Map<UUID, String> found = tenantTransactionRunner.inTenant(tenantId, () -> {
                Map<UUID, String> ids = new LinkedHashMap<>();
                for (Invoice invoice :
                        invoiceRepository.findOpen(clock.instant().minus(FOLLOW_PAID_FOR), Limit.of(BATCH_SIZE))) {
                    invoice.xeroInvoiceId().ifPresent(xeroId -> ids.put(invoice.getId(), xeroId));
                }
                return ids;
            });
            Map<UUID, String> open = new LinkedHashMap<>(found);
            // One that failed to copy is still the least recently asked: not again in this pass
            open.keySet().removeAll(asked);
            if (open.isEmpty()) {
                break;
            }
            asked.addAll(open.keySet());
            Map<String, XeroInvoice> fromXero = new HashMap<>();
            List<String> xeroIds = new ArrayList<>(open.values());
            for (int from = 0; from < xeroIds.size(); from += REQUEST_SIZE) {
                List<String> part = xeroIds.subList(from, Math.min(from + REQUEST_SIZE, xeroIds.size()));
                for (XeroInvoice invoice : xeroClient.getInvoices(access.token(), access.xeroTenantId(), part)) {
                    fromXero.put(invoice.id(), invoice);
                }
            }
            for (UUID invoiceId : open.keySet()) {
                // An id Xero does not know is asked about later than the others
                allCopied &= copy(tenantId, invoiceId, fromXero::get, askedAt, today);
            }
            if (found.size() < BATCH_SIZE) {
                break;
            }
        }
        return new Followed(true, true, allCopied);
    }

    /**
     * One invoice per transaction: a clash with a member's change at the same time loses one invoice, not all.
     * Returns whether it was copied.
     */
    private boolean copy(
            UUID tenantId, UUID invoiceId, Function<String, XeroInvoice> answerFor, Instant askedAt, LocalDate today) {
        try {
            tenantTransactionRunner.inTenant(tenantId, () -> {
                invoiceRepository
                        .findById(invoiceId)
                        .ifPresent(invoice -> xeroInvoiceCopier.copy(
                                invoice, invoice.xeroInvoiceId().map(answerFor), askedAt, today));
                return null;
            });
            return true;
        } catch (RuntimeException e) {
            LOG.warn("Invoice {} not updated: {}", invoiceId, e.getClass().getSimpleName());
            return false;
        }
    }

    private void handleFailure(UUID tenantId, int attempt, XeroException e) {
        Instant now = clock.instant();
        if (e.authFailed()) {
            // A token that looked good was refused: the next sync refreshes it. Only a refused refresh marks the
            // connection (XeroConnectionService.accessFor)
            tenantTransactionRunner.inTenant(tenantId, () -> {
                xeroConnectionService.dropAccessToken();
                return null;
            });
            failed(tenantId, e.code(), Optional.empty());
            return;
        }
        if (e.rateLimited()) {
            Duration wait = e.retryAfter().orElse(DEFAULT_RATE_LIMIT_WAIT);
            Instant until = now.plus(wait);
            failed(tenantId, e.code(), Optional.of(until));
            if (wait.compareTo(LONGEST_RETRY_WAIT) <= 0) {
                jobScheduler.schedule(until, () -> retrySync(tenantId, attempt));
            }
            return;
        }
        Optional<Instant> failingSince = failed(tenantId, e.code(), Optional.empty());
        if (!e.retryable() || failingSince.isEmpty()) {
            return;
        }
        int next = attempt + 1;
        // Every sync that fails in this run of trouble (hourly, webhook, retries) asks for the same retries: one chain
        retryDelay(attempt)
                .ifPresent(delay -> jobScheduler.schedule(
                        retryJobId(tenantId, failingSince.get(), next),
                        now.plus(delay),
                        () -> retrySync(tenantId, next)));
    }

    /**
     * Records the failure; the members who manage settings are told when it is time (once). Returns since when
     * syncs fail without a break.
     */
    private Optional<Instant> failed(UUID tenantId, String code, Optional<Instant> pausedUntil) {
        return tenantTransactionRunner.inTenant(
                tenantId, () -> xeroConnectionService.recordSyncFailure(code, pausedUntil));
    }

    private void tellOverdueOwnInvoices(UUID tenantId) {
        tenantTransactionRunner.inTenant(tenantId, () -> {
            LocalDate today = today();
            invoiceRepository
                    .findOwnOverdue(today, Limit.of(BATCH_SIZE))
                    .forEach(invoice -> xeroInvoiceCopier.tellIfOverdue(invoice, today));
            return null;
        });
    }

    /**
     * Invoices whose job was lost or whose result could not be saved are made again (safe: the invoice id is the
     * idempotency key).
     */
    private void remakeStuckInvoices(UUID tenantId) {
        for (UUID stuck : tenantTransactionRunner.inTenant(
                tenantId,
                () -> invoiceRepository.findStuck(clock.instant().minus(STUCK_AFTER), Limit.of(BATCH_SIZE)).stream()
                        .map(Invoice::getId)
                        .toList())) {
            createInvoiceJob.enqueueNow(tenantId, stuck);
        }
    }

    /** When the sync for the events of this minute runs: just after the minute ends. Package-private for the test. */
    static Instant burstEnds(Instant now) {
        return now.truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(1)).plusSeconds(5);
    }

    /** The same id for every event of one business in one minute. Package-private for the unit test. */
    static UUID burstJobId(UUID tenantId, Instant now) {
        return minuteJobId("xero-webhook-sync", tenantId, now);
    }

    /** The same id for every job of this kind for one business in one minute. */
    static UUID minuteJobId(String kind, UUID tenantId, Instant now) {
        return jobId(kind + ":" + tenantId + ":" + now.truncatedTo(ChronoUnit.MINUTES));
    }

    /** The same id for a retry of one run of trouble, whichever failed sync asks. Package-private for the test. */
    static UUID retryJobId(UUID tenantId, Instant failingSince, int attempt) {
        return jobId("xero-sync-retry:" + tenantId + ":" + failingSince + ":" + attempt);
    }

    private static UUID jobId(String key) {
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    /** Where the incremental request starts: a little before the cursor. Package-private for the unit test. */
    static Instant changedSince(Instant cursor) {
        return cursor.minus(OVERLAP);
    }

    /**
     * When to try again after trouble that may pass (Xero or the network did not answer): after 2, 10 and 30
     * minutes, then not before the hourly sync. Package-private for the unit test.
     */
    static Optional<Duration> retryDelay(int attempt) {
        return switch (attempt) {
            case 1 -> Optional.of(Duration.ofMinutes(2));
            case 2 -> Optional.of(Duration.ofMinutes(10));
            case 3 -> Optional.of(Duration.ofMinutes(30));
            default -> Optional.empty();
        };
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
                        where i.deleted_at is null and i.source = 'XERO' and i.tenant_id in (select id from tenants where deleted_at is null and status <> 'SUSPENDED') and (
                              (i.status in ('DRAFT', 'SUBMITTED', 'AUTHORISED') and i.source_invoice_id is not null)
                           or i.paid_at >= now() - interval '60 days'
                           or (i.status = 'CREATING' and i.updated_at < now() - interval '15 minutes'))
                        union
                        select i.tenant_id from invoices i
                        where i.deleted_at is null and i.source = 'CRM' and i.status = 'AUTHORISED'
                          and i.overdue_notified_at is null and i.due_date <= current_date
                          and i.tenant_id in (select id from tenants where deleted_at is null and status <> 'SUSPENDED')
                        """).query(UUID.class).list();
    }
}
