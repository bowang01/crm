package nz.co.fernwork.crm.sales.project;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ProjectRepository extends Repository<Project, UUID> {

    Project save(Project project);

    /** The project of a lead within the access scope. */
    @Query("select project from Project project where project.leadId = :leadId")
    Optional<Project> findByLeadId(UUID leadId);

    /** The project locked for the change, within the access scope. After its customer. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select project from Project project where project.id = :id")
    Optional<Project> findAndLockById(UUID id);

    /** The customer of a project within the access scope, read before the customer is locked. */
    @Query("select project.customerId from Project project where project.id = :id")
    Optional<UUID> findCustomerId(UUID id);

    void flush();
}
