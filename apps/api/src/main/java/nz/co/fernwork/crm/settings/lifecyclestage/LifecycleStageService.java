package nz.co.fernwork.crm.settings.lifecyclestage;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Manages the lifecycle stages of the current tenant. */
@Service
public class LifecycleStageService {

    /** The customer statuses tenant_settings points to. */
    public record DefaultCustomerStages(UUID newCustomerStageId, UUID wonCustomerStageId) {}

    private final LifecycleStageRepository lifecycleStageRepository;

    LifecycleStageService(LifecycleStageRepository lifecycleStageRepository) {
        this.lifecycleStageRepository = lifecycleStageRepository;
    }

    /** The stages a new tenant starts with (docs/database-schema.md, lifecycle_stages). */
    @Transactional(propagation = Propagation.MANDATORY)
    public DefaultCustomerStages createDefaultStages() {
        int position = 0;
        lifecycleStageRepository.save(new LifecycleStage(StageKind.LEAD, "New", "gray", ++position, null, false));
        lifecycleStageRepository.save(new LifecycleStage(StageKind.LEAD, "Contacted", "cyan", ++position, null, false));
        lifecycleStageRepository.save(new LifecycleStage(StageKind.LEAD, "Quoted", "blue", ++position, null, true));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.LEAD, "Negotiation", "yellow", ++position, null, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.LEAD, "Won", "green", ++position, StageOutcome.WON, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.LEAD, "Lost", "red", ++position, StageOutcome.LOST, false));
        lifecycleStageRepository.save(new LifecycleStage(
                StageKind.LEAD, "Disqualified", "gray", ++position, StageOutcome.DISQUALIFIED, false));

        position = 0;
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.PROJECT, "Planned", "gray", ++position, null, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.PROJECT, "In progress", "blue", ++position, null, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.PROJECT, "On hold", "yellow", ++position, null, false));
        lifecycleStageRepository.save(
                new LifecycleStage(StageKind.PROJECT, "Completed", "green", ++position, StageOutcome.COMPLETED, false));

        position = 0;
        UUID prospect = lifecycleStageRepository
                .save(new LifecycleStage(StageKind.CUSTOMER, "Prospect", "blue", ++position, null, false))
                .getId();
        UUID active = lifecycleStageRepository
                .save(new LifecycleStage(StageKind.CUSTOMER, "Active", "green", ++position, null, false))
                .getId();
        lifecycleStageRepository.save(new LifecycleStage(StageKind.CUSTOMER, "Past", "gray", ++position, null, false));
        return new DefaultCustomerStages(prospect, active);
    }
}
