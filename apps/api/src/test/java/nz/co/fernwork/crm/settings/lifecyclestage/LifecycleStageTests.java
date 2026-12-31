package nz.co.fernwork.crm.settings.lifecyclestage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import nz.co.fernwork.crm.shared.web.CrmException;
import org.junit.jupiter.api.Test;

/** The rules of a stage, without the database. */
class LifecycleStageTests {

    @Test
    void aFixedStageKeepsItsNameAndCannotBeDeleted() {
        LifecycleStage won = new LifecycleStage(StageKind.LEAD, "Won", "green", 5, StageOutcome.WON, false);

        assertThatThrownBy(() -> won.changeOpenStage("Done", "blue", false)).isInstanceOf(CrmException.class);
        assertThatThrownBy(() -> won.delete(Instant.now())).isInstanceOf(CrmException.class);
        won.changeColor("blue");
        assertThat(won.getColor()).isEqualTo("blue");
        assertThat(won.getName()).isEqualTo("Won");
    }

    @Test
    void onlyALeadStageCanNeedAQuote() {
        LifecycleStage projectStage = LifecycleStage.open(StageKind.PROJECT, "Planned", "gray", 1, true);
        LifecycleStage leadStage = LifecycleStage.open(StageKind.LEAD, "Quoted", "blue", 3, true);

        assertThat(projectStage.isNeedsQuote()).isFalse();
        assertThat(leadStage.isNeedsQuote()).isTrue();
        leadStage.changeOpenStage("Quoted", "blue", false);
        assertThat(leadStage.isNeedsQuote()).isFalse();
    }

    @Test
    void anOpenStageCanBeDeleted() {
        LifecycleStage stage = LifecycleStage.open(StageKind.CUSTOMER, "Past", "gray", 3, false);

        stage.delete(Instant.parse("2026-12-18T00:00:00Z"));

        assertThat(stage.getDeletedAt()).contains(Instant.parse("2026-12-18T00:00:00Z"));
    }
}
