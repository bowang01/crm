package nz.co.fernwork.crm.sales.project;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ProjectRepository extends Repository<Project, UUID> {

    Project save(Project project);

    /** The project of a lead within the access scope. */
    @Query("select project from Project project where project.leadId = :leadId")
    Optional<Project> findByLeadId(UUID leadId);

    void flush();
}
