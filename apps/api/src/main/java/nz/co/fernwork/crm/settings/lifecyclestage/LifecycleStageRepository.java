package nz.co.fernwork.crm.settings.lifecyclestage;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface LifecycleStageRepository extends Repository<LifecycleStage, UUID> {

    LifecycleStage save(LifecycleStage stage);

    List<LifecycleStage> findByKindOrderByPosition(StageKind kind);

    /** The stages of one kind, locked against other saves and against new links to them. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select stage from LifecycleStage stage where stage.kind = :kind order by stage.position")
    List<LifecycleStage> findAndLockByKind(StageKind kind);

    /** One stage, locked so it cannot be deleted while a link to it is written (for share). */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select stage from LifecycleStage stage where stage.id = :id")
    Optional<LifecycleStage> findAndLockSharedById(UUID id);

    /** The stages of one kind in their order, locked so none of them is deleted or reordered meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select stage from LifecycleStage stage where stage.kind = :kind order by stage.position")
    List<LifecycleStage> findAndLockSharedByKind(StageKind kind);

    void flush();
}
