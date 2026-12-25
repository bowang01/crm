package nz.co.fernwork.crm.activities.task;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.activities.notification.NotificationEntityType;
import nz.co.fernwork.crm.activities.notification.NotificationService;
import nz.co.fernwork.crm.activities.notification.NotificationType;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.annotations.Recurring;
import org.jobrunr.scheduling.JobScheduler;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Tells the assignee of a task when its reminder time has come (TASK_DUE notification). Every minute one
 * job finds the tenants that have a reminder due; one job per tenant then sends them, so each job carries
 * the tenant it works for (docs/architecture.md, "Background jobs"). Sending is safe to repeat: a task is
 * marked as reminded in the same transaction, and a changed reminder time makes it due again.
 */
@Component
public class TaskReminderJob {

    /** How many reminders one job sends; the rest follow with the next minute. */
    static final int BATCH_SIZE = 200;

    private final JdbcClient jdbcClient;
    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final TaskRepository taskRepository;
    private final NotificationService notificationService;
    private final Clock clock;

    TaskReminderJob(
            JdbcClient jdbcClient,
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            TaskRepository taskRepository,
            NotificationService notificationService,
            Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.taskRepository = taskRepository;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    /** Queues one job for every tenant that has a reminder due. */
    @Recurring(id = "task-reminders", cron = "* * * * *")
    @Job(name = "Find the tenants with task reminders due")
    public void queueDueReminders() {
        for (UUID tenantId : tenantsWithDueReminders()) {
            jobScheduler.enqueue(() -> sendDueReminders(tenantId));
        }
    }

    /** Sends the reminders of one tenant that are due. */
    @Job(name = "Send the task reminders of one tenant")
    public void sendDueReminders(UUID tenantId) {
        tenantTransactionRunner.inTenant(tenantId, () -> {
            Instant now = clock.instant();
            for (Task task : taskRepository.findDueReminders(now, Limit.of(BATCH_SIZE))) {
                notificationService.notify(
                        task.getOwnerId(), NotificationType.TASK_DUE, NotificationEntityType.TASK, task.getId());
                task.markReminded(now);
            }
            return null;
        });
    }

    /**
     * Reviewed exception (docs/architecture.md): plain SQL across all tenants, because the job has no tenant
     * yet. It reads tenant ids only; each tenant's rows are read later with the tenant condition.
     */
    List<UUID> tenantsWithDueReminders() {
        return jdbcClient
                .sql("""
                        select distinct tenant_id from tasks
                        where status = 'OPEN' and remind_at <= :now and reminded_at is null and deleted_at is null
                          and tenant_id in (select id from tenants where deleted_at is null and status <> 'SUSPENDED')
                        """)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC)) // remind_at is timestamptz
                .query(UUID.class)
                .list();
    }
}
