package nz.co.fernwork.crm.messaging.mailbox;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.messaging.mailbox.MailServerClient.Batch;
import nz.co.fernwork.crm.messaging.message.MailboxSentMessageService;
import nz.co.fernwork.crm.messaging.spi.FetchedMail;
import nz.co.fernwork.crm.messaging.spi.MailFolder;
import nz.co.fernwork.crm.messaging.spi.MailboxMailListener;
import nz.co.fernwork.crm.messaging.spi.MailboxMailListener.SeenPending;
import nz.co.fernwork.crm.shared.crypto.TokenCipher;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.annotations.Recurring;
import org.jobrunr.scheduling.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Reads the business mailbox of every business once a minute (docs/adr/0018): INBOX, then the Sent folder, in
 * batches of 50, from where the last run stopped, and marks read in the mailbox what was read in the CRM. No
 * database transaction is open while a mail server is asked. A refused password stops the mailbox
 * (NEEDS_RECONNECT); other trouble is noted and tried again next run. Only tenant ids and short codes are logged.
 */
@Component
public class MailboxSyncJob {

    private static final Logger LOG = LoggerFactory.getLogger(MailboxSyncJob.class);

    static final int BATCH_SIZE = 50;

    /** A run stops starting batches after this, so the next minute's run rarely meets it. */
    static final Duration RUN_LIMIT = Duration.ofSeconds(50);

    static final int SEEN_BATCH = 200;

    private final MailboxConnectionRepository connectionRepository;
    private final MailServerClient mailServerClient;
    private final TokenCipher tokenCipher;
    private final MailboxSentMessageService mailboxSentMessageService;
    private final List<MailboxMailListener> listeners;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final JobScheduler jobScheduler;
    private final JdbcClient jdbcClient;
    private final Clock clock;

    MailboxSyncJob(
            MailboxConnectionRepository connectionRepository,
            MailServerClient mailServerClient,
            TokenCipher tokenCipher,
            MailboxSentMessageService mailboxSentMessageService,
            List<MailboxMailListener> listeners,
            TenantTransactionRunner tenantTransactionRunner,
            JobScheduler jobScheduler,
            JdbcClient jdbcClient,
            Clock clock) {
        this.connectionRepository = connectionRepository;
        this.mailServerClient = mailServerClient;
        this.tokenCipher = tokenCipher;
        this.mailboxSentMessageService = mailboxSentMessageService;
        this.listeners = listeners;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.jobScheduler = jobScheduler;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
    }

    /** Queues one run for every business whose mailbox works; a run of the same minute is queued once. */
    @Recurring(id = "mailbox-sync", cron = "* * * * *")
    @Job(name = "Find the businesses with a mailbox to read")
    public void queueTenants() {
        Instant now = clock.instant();
        for (UUID tenantId : tenantsWithActiveMailbox()) {
            jobScheduler.enqueue(minuteJobId("mailbox-sync", tenantId, now), () -> syncTenant(tenantId));
        }
    }

    @Job(name = "Read the business mailbox of one business", retries = 0)
    public void syncTenant(UUID tenantId) {
        Instant deadline = clock.instant().plus(RUN_LIMIT);
        if (!readFolder(tenantId, MailFolder.INBOX, deadline)) {
            return;
        }
        tenantTransactionRunner.inTenant(tenantId, () -> {
            connectionRepository.findAndLockCurrent().ifPresent(connection -> connection.synced(clock.instant()));
            return null;
        });
        readFolder(tenantId, MailFolder.SENT, deadline);
        markSeen(tenantId);
    }

    @Job(name = "Mark mail read in the business mailbox", retries = 0)
    public void markSeen(UUID tenantId) {
        List<SeenPending> pending = tenantTransactionRunner.inTenant(
                tenantId,
                () -> listeners.stream()
                        .flatMap(listener -> listener.seenPending(SEEN_BATCH).stream())
                        .toList());
        if (pending.isEmpty()) {
            return;
        }
        Optional<Reading> reading = tenantTransactionRunner.inTenant(tenantId, () -> reading(MailFolder.INBOX));
        if (reading.isEmpty()) {
            return;
        }
        Map<Long, List<SeenPending>> byValidity =
                pending.stream().collect(Collectors.groupingBy(SeenPending::uidValidity));
        for (Map.Entry<Long, List<SeenPending>> group : byValidity.entrySet()) {
            try {
                mailServerClient.markSeen(
                        reading.get().settings(),
                        "INBOX",
                        group.getKey(),
                        group.getValue().stream().map(SeenPending::uid).toList());
            } catch (MailServerException e) {
                failed(tenantId, e);
                return;
            }
            tenantTransactionRunner.inTenant(tenantId, () -> {
                listeners.forEach(listener -> listener.seenDone(group.getValue()));
                return null;
            });
        }
    }

    /** Reads one folder until it is done or the run is out of time; false when the server failed. */
    private boolean readFolder(UUID tenantId, MailFolder folder, Instant deadline) {
        while (clock.instant().isBefore(deadline)) {
            Optional<Reading> reading = tenantTransactionRunner.inTenant(tenantId, () -> reading(folder));
            if (reading.isEmpty()) {
                // No working mailbox, or no Sent folder
                return folder == MailFolder.SENT;
            }
            Reading plan = reading.get();
            Batch batch;
            try {
                batch = mailServerClient.fetchAfter(plan.settings(), plan.folderName(), plan.position(), BATCH_SIZE);
            } catch (MailServerException e) {
                failed(tenantId, e);
                return false;
            }
            SyncPosition.Plan next = plan.position().plan(batch.uidValidity(), batch.uidNext());
            if (!next.read()) {
                LOG.info("Folder {} of tenant {} was renumbered; reading goes on from its end", folder, tenantId);
                store(tenantId, folder, plan.position(), next.position());
                return true;
            }
            for (MailServerClient.RawMail raw : batch.mails()) {
                FetchedMail mail = MailParser.parse(raw.uid(), raw.raw(), raw.headersOnly());
                handle(tenantId, folder, plan.address(), mail, batch.uidValidity());
                store(tenantId, folder, plan.position(), new SyncPosition(batch.uidValidity(), raw.uid()));
            }
            if (!batch.more()) {
                return true;
            }
        }
        return true;
    }

    /** One message: a bounce, unwanted, ours already, or handed to the inbox. A failure skips only this one. */
    private void handle(UUID tenantId, MailFolder folder, String address, FetchedMail mail, long uidValidity) {
        try {
            if (folder == MailFolder.INBOX) {
                switch (MailboxRules.inbound(mail, address)) {
                    case BOUNCE ->
                        tenantTransactionRunner.inTenant(
                                tenantId, () -> mailboxSentMessageService.bounced(MailboxRules.reportedIds(mail)));
                    case DROP -> {
                        // Not wanted in the inbox
                    }
                    case KEEP -> listeners.forEach(listener -> listener.received(tenantId, mail, uidValidity));
                }
                return;
            }
            boolean sentByCrm = mail.messageId().isPresent()
                    && tenantTransactionRunner.inTenant(
                            tenantId,
                            () -> mailboxSentMessageService.isSent(
                                    mail.messageId().get()));
            if (!sentByCrm && MailboxRules.writtenByMailbox(mail, address)) {
                listeners.forEach(listener -> listener.written(tenantId, address, mail, uidValidity));
            }
        } catch (RuntimeException e) {
            // A message that cannot be stored must not stop the mailbox; it is skipped, and nothing about it logged
            LOG.warn(
                    "A message of folder {} of tenant {} was skipped: {}",
                    folder,
                    tenantId,
                    e.getClass().getSimpleName());
        }
    }

    private Optional<Reading> reading(MailFolder folder) {
        return connectionRepository
                .findCurrent()
                .filter(connection -> connection.getStatus() == MailboxStatus.ACTIVE)
                .flatMap(connection -> {
                    Optional<String> folderName =
                            folder == MailFolder.INBOX ? Optional.of("INBOX") : connection.getSentFolder();
                    Optional<SyncPosition> position = connection.position(folder);
                    Optional<String> password = connection.getPasswordEncrypted();
                    if (folderName.isEmpty() || position.isEmpty() || password.isEmpty()) {
                        return Optional.empty();
                    }
                    return Optional.of(new Reading(
                            connection.getEmailAddress(),
                            connection.settings(tokenCipher.decrypt(password.get())),
                            folderName.get(),
                            position.get()));
                });
    }

    /**
     * Moves the position on, only from the one this batch was read at: a reconnect in the meantime (new
     * position) is not overwritten.
     */
    private void store(UUID tenantId, MailFolder folder, SyncPosition readFrom, SyncPosition to) {
        tenantTransactionRunner.inTenant(tenantId, () -> {
            connectionRepository
                    .findAndLockCurrent()
                    .ifPresent(connection -> connection
                            .position(folder)
                            .filter(current -> current.uidValidity() == readFrom.uidValidity()
                                    || current.uidValidity() == to.uidValidity())
                            .ifPresent(current -> connection.setPosition(
                                    folder,
                                    current.uidValidity() == to.uidValidity() ? current.readUpTo(to.lastUid()) : to)));
            return null;
        });
    }

    private void failed(UUID tenantId, MailServerException e) {
        LOG.warn("Business mailbox of tenant {} could not be read (code {})", tenantId, e.code());
        tenantTransactionRunner.inTenant(tenantId, () -> {
            connectionRepository.findAndLockCurrent().ifPresent(connection -> {
                if (e.authentication()) {
                    connection.markNeedsReconnect(e.code());
                } else {
                    connection.syncFailed(e.code());
                }
            });
            return null;
        });
    }

    /**
     * The businesses whose mailbox works, ids only. Across tenants on purpose (the reviewed exception in
     * docs/architecture.md): one run is queued per business.
     */
    List<UUID> tenantsWithActiveMailbox() {
        return jdbcClient.sql("""
                        select c.tenant_id from mailbox_connections c
                        join tenants t on t.id = c.tenant_id and t.deleted_at is null and t.status <> 'SUSPENDED'
                        where c.deleted_at is null and c.status = 'ACTIVE'
                        """).query(UUID.class).list();
    }

    static UUID minuteJobId(String kind, UUID tenantId, Instant now) {
        String key = kind + ":" + tenantId + ":" + now.truncatedTo(ChronoUnit.MINUTES);
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    private record Reading(String address, MailServerSettings settings, String folderName, SyncPosition position) {}
}
