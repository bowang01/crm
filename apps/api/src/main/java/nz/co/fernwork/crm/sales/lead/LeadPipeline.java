package nz.co.fernwork.crm.sales.lead;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LeadOutcome;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedLeadStage;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * The lead stages of one tenant: the open stages in their order, then the fixed outcomes Won, Lost and
 * Disqualified (docs/domain-model.md, "Stages").
 */
final class LeadPipeline {

    /** One stage; open stages have no outcome. */
    record Stage(UUID id, int position, Optional<LeadOutcome> outcome, boolean needsQuote) {

        boolean isOpen() {
            return outcome.isEmpty();
        }

        boolean is(LeadOutcome value) {
            return outcome.equals(Optional.of(value));
        }
    }

    private final List<Stage> stages;

    private LeadPipeline(List<Stage> stages) {
        this.stages =
                stages.stream().sorted(Comparator.comparingInt(Stage::position)).toList();
        if (this.stages.stream().noneMatch(Stage::isOpen)) {
            throw new IllegalStateException("A tenant always has an open lead stage");
        }
    }

    static LeadPipeline of(List<LinkedLeadStage> linked) {
        return new LeadPipeline(linked.stream()
                .map(stage -> new Stage(stage.id(), stage.position(), stage.outcome(), stage.needsQuote()))
                .toList());
    }

    /** For unit tests. */
    static LeadPipeline ofStages(List<Stage> stages) {
        return new LeadPipeline(stages);
    }

    /** Where a new lead starts. */
    Stage first() {
        return stages.stream().filter(Stage::isOpen).findFirst().orElseThrow();
    }

    /** A stage of this tenant; VALIDATION_FAILED for any other id. */
    Stage stage(UUID id) {
        return find(id).orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not a lead stage"));
    }

    Optional<Stage> find(UUID id) {
        return stages.stream().filter(stage -> stage.id().equals(id)).findFirst();
    }

    /** The fixed Won stage. */
    Stage won() {
        return stages.stream()
                .filter(stage -> stage.is(LeadOutcome.WON))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("A tenant always has the Won stage"));
    }

    /** The first open stage that needs a quote, where the first quote moves a lead that is still before it. */
    Optional<Stage> firstNeedingQuote() {
        return stages.stream().filter(Stage::isOpen).filter(Stage::needsQuote).findFirst();
    }

    /** The open stage after this open stage; empty after the last one, from where only Won follows. */
    Optional<Stage> next(Stage current) {
        return stages.stream()
                .filter(Stage::isOpen)
                .filter(stage -> stage.position() > current.position())
                .findFirst();
    }
}
