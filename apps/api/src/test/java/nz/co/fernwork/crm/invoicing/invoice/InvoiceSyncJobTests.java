package nz.co.fernwork.crm.invoicing.invoice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceSyncJob.Followed;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceSyncJob.Outcome;
import org.junit.jupiter.api.Test;

class InvoiceSyncJobTests {

    @Test
    void theIncrementalRequestStartsFiveMinutesBeforeTheCursor() {
        assertThat(InvoiceSyncJob.changedSince(Instant.parse("2026-12-25T02:00:00Z")))
                .isEqualTo(Instant.parse("2026-12-25T01:55:00Z"));
    }

    @Test
    void troubleThatMayPassIsTriedAgainAfterTwoTenAndThirtyMinutesThenLeftToTheHourlySync() {
        assertThat(InvoiceSyncJob.retryDelay(1)).contains(Duration.ofMinutes(2));
        assertThat(InvoiceSyncJob.retryDelay(2)).contains(Duration.ofMinutes(10));
        assertThat(InvoiceSyncJob.retryDelay(3)).contains(Duration.ofMinutes(30));
        assertThat(InvoiceSyncJob.retryDelay(4)).isEmpty();
    }

    private static final Followed ALL = new Followed(true, true, true);
    private static final Followed ONE_FAILED = new Followed(true, true, false);
    private static final Followed TOO_MANY = new Followed(true, false, true);

    @Test
    void everyChangeReadAndCopiedMovesTheCursorWithoutAPassById() {
        assertThat(InvoiceSyncJob.outcome(ALL, Followed.NOT_RUN)).isEqualTo(new Outcome(true, false));
    }

    @Test
    void aChangedInvoiceThatFailedToCopyKeepsTheCursorSoTheNextSyncFetchesItAgain() {
        assertThat(InvoiceSyncJob.outcome(ONE_FAILED, Followed.NOT_RUN)).isEqualTo(new Outcome(false, false));
        assertThat(InvoiceSyncJob.outcome(ONE_FAILED, ALL)).isEqualTo(new Outcome(false, true));
    }

    @Test
    void tooManyChangesAreReplacedByAPassByIdThatMovesTheCursor() {
        assertThat(InvoiceSyncJob.outcome(TOO_MANY, ALL)).isEqualTo(new Outcome(true, true));
    }

    @Test
    void withoutACursorAPassByIdSetsItAndCountsAsTheDailyPassEvenWhenSomeInvoicesFailed() {
        // A business with more open invoices than one pass asks about, or one invoice that keeps failing, must
        // not keep every sync from becoming incremental
        assertThat(InvoiceSyncJob.outcome(Followed.NOT_RUN, ALL)).isEqualTo(new Outcome(true, true));
        assertThat(InvoiceSyncJob.outcome(Followed.NOT_RUN, ONE_FAILED)).isEqualTo(new Outcome(true, true));
    }

    @Test
    void everyFailedSyncOfOneRunOfTroubleAsksForTheSameRetry() {
        UUID tenant = UUID.randomUUID();
        Instant since = Instant.parse("2026-12-25T02:00:00Z");

        assertThat(InvoiceSyncJob.retryJobId(tenant, since, 2)).isEqualTo(InvoiceSyncJob.retryJobId(tenant, since, 2));
        assertThat(InvoiceSyncJob.retryJobId(tenant, since, 2))
                .isNotEqualTo(InvoiceSyncJob.retryJobId(tenant, since, 3));
        assertThat(InvoiceSyncJob.retryJobId(tenant, since, 2))
                .isNotEqualTo(InvoiceSyncJob.retryJobId(tenant, since.plusSeconds(1), 2));
        assertThat(InvoiceSyncJob.retryJobId(tenant, since, 2))
                .isNotEqualTo(InvoiceSyncJob.retryJobId(UUID.randomUUID(), since, 2));
    }

    @Test
    void clicksOfOneMinuteQueueOneSyncAndAFullResyncIsNotSwallowedByASyncNow() {
        UUID tenant = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-25T02:00:10Z");

        assertThat(InvoiceSyncJob.minuteJobId("xero-sync-now", tenant, now))
                .isEqualTo(InvoiceSyncJob.minuteJobId("xero-sync-now", tenant, now.plusSeconds(40)));
        assertThat(InvoiceSyncJob.minuteJobId("xero-sync-now", tenant, now))
                .isNotEqualTo(InvoiceSyncJob.minuteJobId("xero-full-sync", tenant, now));
    }
}
