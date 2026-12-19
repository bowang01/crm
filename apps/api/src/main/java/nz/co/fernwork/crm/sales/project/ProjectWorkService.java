package nz.co.fernwork.crm.sales.project;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The project side of activities, tasks and meetings (the activities module, through
 * sales.spi.WorkRecordService): which projects the member may open, and the locks for adding work to one.
 */
@Service
public class ProjectWorkService {

    private final ProjectRepository projectRepository;
    private final ProjectQueries projectQueries;
    private final CustomerService customerService;

    ProjectWorkService(
            ProjectRepository projectRepository, ProjectQueries projectQueries, CustomerService customerService) {
        this.projectRepository = projectRepository;
        this.projectQueries = projectQueries;
        this.customerService = customerService;
    }

    /** The project within the member's access scope; empty when it does not exist or cannot be opened. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<WorkProject> find(UUID projectId) {
        return projectQueries
                .find(projectId)
                .map(row -> new WorkProject(
                        row.id(),
                        row.customerId(),
                        row.name(),
                        Optional.ofNullable(row.ownerId()),
                        Optional.ofNullable(row.teamId())));
    }

    /** Locks the customer, then the project. NOT_FOUND outside the access scope or when the customer is gone. */
    @Transactional(propagation = Propagation.MANDATORY)
    public WorkProject lock(UUID projectId) {
        UUID customerId =
                projectRepository.findCustomerId(projectId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!customerService.lockForLeadChange(customerId)) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        Project project =
                projectRepository.findAndLockById(projectId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return new WorkProject(
                project.getId(), project.getCustomerId(), project.getName(), project.getOwnerId(), project.getTeamId());
    }

    /** A project that work belongs to. */
    public record WorkProject(UUID id, UUID customerId, String name, Optional<UUID> ownerId, Optional<UUID> teamId) {}
}
