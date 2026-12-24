package nz.co.fernwork.crm.sales.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedProjectStage;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class ProjectTests {

    private static final LinkedProjectStage PLANNED = new LinkedProjectStage(UUID.randomUUID(), 1, false);
    private static final LinkedProjectStage IN_PROGRESS = new LinkedProjectStage(UUID.randomUUID(), 2, false);
    private static final LinkedProjectStage COMPLETED = new LinkedProjectStage(UUID.randomUUID(), 4, true);
    private static final List<LinkedProjectStage> STAGES = List.of(PLANNED, IN_PROGRESS, COMPLETED);
    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00Z");

    @Test
    void aNewProjectStartsAtTheFirstStatusForTheGivenOwner() {
        UUID owner = UUID.randomUUID();
        Project project = project(owner);

        assertThat(project.getStageId()).isEqualTo(PLANNED.id());
        assertThat(project.getOwnerId()).contains(owner);
        assertThat(project.getName()).isEqualTo("Deck");
    }

    @Test
    void aProjectMovesToAnyStatusAndCompletedSetsTheCompletionTime() {
        Project project = project(UUID.randomUUID());

        project.moveTo(STAGES, COMPLETED.id(), NOW);
        assertThat(project.getStageId()).isEqualTo(COMPLETED.id());
        assertThat(project.getCompletedAt()).contains(NOW);

        project.moveTo(STAGES, PLANNED.id(), NOW.plusSeconds(60));
        assertThat(project.getStageId()).isEqualTo(PLANNED.id());
        assertThat(project.getCompletedAt()).isEmpty();
    }

    @Test
    void movingToTheSameOrAnUnknownStatusIsRefused() {
        Project project = project(UUID.randomUUID());

        assertThatThrownBy(() -> project.moveTo(STAGES, PLANNED.id(), NOW))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
        assertThatThrownBy(() -> project.moveTo(STAGES, UUID.randomUUID(), NOW))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void aProjectIsHandedOverWithTheTeamAlsoWhenCompletedButNotToItsOwner() {
        UUID newOwner = UUID.randomUUID();
        UUID newTeam = UUID.randomUUID();
        Project project = project(UUID.randomUUID());
        project.moveTo(STAGES, COMPLETED.id(), NOW);

        project.handOver(newOwner, Optional.of(newTeam));

        assertThat(project.getOwnerId()).contains(newOwner);
        assertThat(project.getTeamId()).contains(newTeam);
        assertThatThrownBy(() -> project.handOver(newOwner, Optional.of(newTeam)))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
    }

    private static Project project(UUID owner) {
        return Project.create(
                UUID.randomUUID(),
                new ProjectJob(
                        "Deck",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty()),
                owner,
                Optional.empty(),
                PLANNED.id());
    }
}
