package nz.co.fernwork.crm.delivery.checklist;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ChecklistRepository extends Repository<ProjectChecklist, UUID> {

    ProjectChecklist save(ProjectChecklist checklist);

    /** Read without a lock. Access is checked through the project by the caller. */
    @Query("select checklist from ProjectChecklist checklist where checklist.projectId = :projectId")
    Optional<ProjectChecklist> findByProject(UUID projectId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select checklist from ProjectChecklist checklist where checklist.projectId = :projectId")
    Optional<ProjectChecklist> findAndLockByProject(UUID projectId);

    void flush();
}
