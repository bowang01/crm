package nz.co.fernwork.crm.settings.lifecyclestage;

import java.util.UUID;
import org.springframework.data.repository.Repository;

interface LifecycleStageRepository extends Repository<LifecycleStage, UUID> {

    LifecycleStage save(LifecycleStage stage);
}
