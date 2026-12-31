package nz.co.fernwork.crm.sales.lead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.LeadPerson;
import nz.co.fernwork.crm.sales.customer.PrivacyNoticeStatus;
import nz.co.fernwork.crm.sales.lead.LeadPipeline.Stage;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LeadOutcome;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class LeadTests {

    private static final Stage NEW = open(1, false);
    private static final Stage CONTACTED = open(2, false);
    private static final Stage QUOTED = open(3, true);
    private static final Stage NEGOTIATION = open(4, false);
    private static final Stage WON = closed(5, LeadOutcome.WON);
    private static final Stage LOST = closed(6, LeadOutcome.LOST);
    private static final Stage DISQUALIFIED = closed(7, LeadOutcome.DISQUALIFIED);
    // Given out of order: the pipeline sorts by position
    private static final LeadPipeline PIPELINE =
            LeadPipeline.ofStages(List.of(WON, NEW, QUOTED, CONTACTED, NEGOTIATION, LOST, DISQUALIFIED));
    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00Z");
    private static final Optional<String> REASON = Optional.of("Went elsewhere");

    @Test
    void aNewLeadStartsAtTheFirstOpenStageWithTheGivenDetails() {
        UUID owner = UUID.randomUUID();
        Lead lead = Lead.create(
                UUID.randomUUID(),
                job("Deck"),
                new LeadPerson("Mere", Optional.of("Kauri Ltd"), Optional.empty(), Optional.empty(), Optional.empty()),
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                true,
                owner,
                Optional.empty(),
                PIPELINE);

        assertThat(lead.getStageId()).isEqualTo(NEW.id());
        assertThat(lead.getOwnerId()).contains(owner);
        assertThat(lead.isClosed()).isFalse();
        assertThat(lead.hasQuote()).isFalse();
        assertThat(lead).extracting("privacyNoticeStatus").isEqualTo(PrivacyNoticeStatus.PENDING);
        assertThat(lead.creationHistory(NOW).getFromStageId()).isEmpty();
    }

    @Test
    void aNewLeadCannotStartAtAStageThatRequiresAQuote() {
        LeadPipeline pipeline = LeadPipeline.ofStages(List.of(open(1, true)));
        assertCode(
                () -> Lead.create(
                        UUID.randomUUID(),
                        job("Deck"),
                        new LeadPerson("Mere", Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()),
                        Optional.of(UUID.randomUUID()),
                        Optional.empty(),
                        false,
                        UUID.randomUUID(),
                        Optional.empty(),
                        pipeline),
                ErrorCode.QUOTE_REQUIRED);
    }

    @Test
    void aNormalMoveGoesToTheNextOpenStageOnly() {
        Lead lead = lead();

        LeadStageHistory history = lead.moveTo(PIPELINE, CONTACTED.id(), Optional.empty(), NOW);

        assertThat(lead.getStageId()).isEqualTo(CONTACTED.id());
        assertThat(history.getFromStageId()).contains(NEW.id());
        assertThat(history.getToStageId()).isEqualTo(CONTACTED.id());
        assertThat(history.isCorrection()).isFalse();
        assertCode(() -> lead.moveTo(PIPELINE, NEGOTIATION.id(), Optional.empty(), NOW), ErrorCode.CONFLICT);
        assertCode(() -> lead.moveTo(PIPELINE, NEW.id(), Optional.empty(), NOW), ErrorCode.CONFLICT);
        assertCode(() -> lead.moveTo(PIPELINE, CONTACTED.id(), Optional.empty(), NOW), ErrorCode.CONFLICT);
    }

    @Test
    void aStageThatNeedsAQuoteIsReachedOnlyWithOne() {
        Lead lead = lead();
        lead.moveTo(PIPELINE, CONTACTED.id(), Optional.empty(), NOW);

        assertCode(() -> lead.moveTo(PIPELINE, QUOTED.id(), Optional.empty(), NOW), ErrorCode.QUOTE_REQUIRED);

        Optional<LeadStageHistory> history = lead.takeQuote(PIPELINE, new BigDecimal("1200.00"), NOW);

        assertThat(lead.getStageId()).isEqualTo(QUOTED.id());
        assertThat(history).hasValueSatisfying(row -> {
            assertThat(row.getFromStageId()).contains(CONTACTED.id());
            assertThat(row.getToStageId()).isEqualTo(QUOTED.id());
            assertThat(row.isCorrection()).isFalse();
            assertThat(row).extracting("amount").isEqualTo(new BigDecimal("1200.00"));
        });
    }

    @Test
    void aLaterQuoteReplacesTheAmountWithoutMovingTheLead() {
        Lead lead = lead();
        lead.takeQuote(PIPELINE, new BigDecimal("1200.00"), NOW);
        lead.moveTo(PIPELINE, NEGOTIATION.id(), Optional.empty(), NOW);

        Optional<LeadStageHistory> history = lead.takeQuote(PIPELINE, new BigDecimal("950.00"), NOW);

        assertThat(history).isEmpty();
        assertThat(lead.getStageId()).isEqualTo(NEGOTIATION.id());
        assertThat(lead.getAmount()).contains(new BigDecimal("950.00"));
    }

    @Test
    void aQuoteDoesNotMoveALeadWhenNoStageNeedsOne() {
        LeadPipeline pipeline = LeadPipeline.ofStages(List.of(NEW, CONTACTED, WON, LOST, DISQUALIFIED));
        Lead lead = lead();

        assertThat(lead.takeQuote(pipeline, BigDecimal.TEN, NOW)).isEmpty();
        assertThat(lead.getStageId()).isEqualTo(NEW.id());
        assertThat(lead.hasQuote()).isTrue();
    }

    @Test
    void aClosedLeadTakesNoQuote() {
        Lead lead = lead();
        lead.moveTo(PIPELINE, DISQUALIFIED.id(), REASON, NOW);

        assertCode(() -> lead.takeQuote(PIPELINE, BigDecimal.TEN, NOW), ErrorCode.LEAD_CLOSED);
    }

    @Test
    void aLeadIsWonFromAnyOpenStageWithTheAgreedAmountAndThenClosed() {
        Lead lead = lead();

        LeadStageHistory history = lead.win(PIPELINE, new BigDecimal("4500.00"), NOW);

        assertThat(lead.getStageId()).isEqualTo(WON.id());
        assertThat(lead.isClosed()).isTrue();
        assertThat(lead.getAmount()).contains(new BigDecimal("4500.00"));
        assertThat(history.getFromStageId()).contains(NEW.id());
        assertThat(history.getToStageId()).isEqualTo(WON.id());
        assertThat(history.getReason()).isEmpty();
        assertCode(() -> lead.win(PIPELINE, BigDecimal.ONE, NOW), ErrorCode.LEAD_CLOSED);
        assertCode(() -> lead.correct(PIPELINE, NEW.id(), Optional.empty(), NOW), ErrorCode.LEAD_WON);
        assertCode(() -> lead.delete(PIPELINE, NOW), ErrorCode.LEAD_WON);
    }

    @Test
    void winningIsNotANormalMoveNorACorrection() {
        Lead lead = lead();

        assertCode(() -> lead.moveTo(PIPELINE, WON.id(), Optional.empty(), NOW), ErrorCode.CONFLICT);
        assertCode(() -> lead.correct(PIPELINE, WON.id(), Optional.empty(), NOW), ErrorCode.CONFLICT);
    }

    @Test
    void withoutAQuoteALeadIsDisqualifiedWithAReasonAndThenClosed() {
        Lead lead = lead();

        assertCode(() -> lead.moveTo(PIPELINE, LOST.id(), REASON, NOW), ErrorCode.QUOTE_REQUIRED);
        assertCode(() -> lead.moveTo(PIPELINE, DISQUALIFIED.id(), Optional.empty(), NOW), ErrorCode.VALIDATION_FAILED);

        LeadStageHistory history = lead.moveTo(PIPELINE, DISQUALIFIED.id(), REASON, NOW);

        assertThat(lead.isClosed()).isTrue();
        assertThat(history.getReason()).isEqualTo(REASON);
        assertCode(() -> lead.change(job("Other")), ErrorCode.LEAD_CLOSED);
        assertCode(() -> lead.moveTo(PIPELINE, CONTACTED.id(), Optional.empty(), NOW), ErrorCode.LEAD_CLOSED);
    }

    @Test
    void withAQuoteALeadIsLostNotDisqualified() {
        Lead lead = lead();
        lead.takeQuote(PIPELINE, BigDecimal.TEN, NOW);

        assertCode(() -> lead.moveTo(PIPELINE, DISQUALIFIED.id(), REASON, NOW), ErrorCode.CONFLICT);

        lead.moveTo(PIPELINE, LOST.id(), REASON, NOW);
        assertThat(lead.getStageId()).isEqualTo(LOST.id());
        assertThat(lead.isClosed()).isTrue();
    }

    @Test
    void aCorrectionGoesAnywhereAndReopensAClosedLead() {
        Lead lead = lead();
        lead.moveTo(PIPELINE, DISQUALIFIED.id(), REASON, NOW);

        LeadStageHistory history = lead.correct(PIPELINE, NEGOTIATION.id(), Optional.empty(), NOW);

        assertThat(history.isCorrection()).isTrue();
        assertThat(lead.getStageId()).isEqualTo(NEGOTIATION.id());
        assertThat(lead.isClosed()).isFalse();
        assertThat(lead).extracting("closedReason").isNull();
        lead.change(job("Bigger deck"));
    }

    @Test
    void aCorrectionKeepsTheQuoteAndReasonRules() {
        Lead lead = lead();

        assertCode(() -> lead.correct(PIPELINE, NEW.id(), Optional.empty(), NOW), ErrorCode.CONFLICT);
        assertCode(() -> lead.correct(PIPELINE, QUOTED.id(), Optional.empty(), NOW), ErrorCode.QUOTE_REQUIRED);
        assertCode(() -> lead.correct(PIPELINE, LOST.id(), REASON, NOW), ErrorCode.QUOTE_REQUIRED);
        assertCode(() -> lead.correct(PIPELINE, DISQUALIFIED.id(), Optional.empty(), NOW), ErrorCode.VALIDATION_FAILED);
        assertCode(() -> lead.correct(PIPELINE, UUID.randomUUID(), Optional.empty(), NOW), ErrorCode.VALIDATION_FAILED);

        lead.correct(PIPELINE, NEGOTIATION.id(), Optional.empty(), NOW);
        assertThat(lead.getStageId()).isEqualTo(NEGOTIATION.id());
    }

    @Test
    void theNextStageAfterTheLastOpenOneIsNone() {
        assertThat(PIPELINE.first()).isEqualTo(NEW);
        assertThat(PIPELINE.next(NEW)).contains(CONTACTED);
        assertThat(PIPELINE.next(NEGOTIATION)).isEmpty();
    }

    private static Lead lead() {
        return Lead.create(
                UUID.randomUUID(),
                job("Deck"),
                new LeadPerson("Mere", Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()),
                // No source recorded
                Optional.empty(),
                Optional.empty(),
                false,
                UUID.randomUUID(),
                Optional.empty(),
                PIPELINE);
    }

    private static LeadJob job(String name) {
        return new LeadJob(
                name, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
    }

    private static Stage open(int position, boolean needsQuote) {
        return new Stage(UUID.randomUUID(), position, Optional.empty(), needsQuote);
    }

    private static Stage closed(int position, LeadOutcome outcome) {
        return new Stage(UUID.randomUUID(), position, Optional.of(outcome), false);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class, ex -> assertThat(ex.code()).isEqualTo(code));
    }
}
