package nz.co.fernwork.crm.sales.project;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Projects of the current tenant. Sprint 5 adds the project of a won lead and names it on the lead; the
 * project pages follow in Sprint 6.
 */
@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final SettingsLinkService settingsLinkService;

    ProjectService(ProjectRepository projectRepository, SettingsLinkService settingsLinkService) {
        this.projectRepository = projectRepository;
        this.settingsLinkService = settingsLinkService;
    }

    /**
     * Writes the project of a lead being won, in the winning transaction. The caller has locked the customer,
     * the lead and the owner's membership; the project statuses and the enquiry type are locked for share
     * here, so neither is deleted meanwhile (docs/architecture.md, "Settings rows in use").
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID createForWonLead(WonLead lead) {
        UUID firstStage = settingsLinkService.lockFirstProjectStage();
        lead.enquiryTypeId().ifPresent(settingsLinkService::lockEnquiryType);
        Project project = projectRepository.save(Project.fromWonLead(lead, firstStage));
        projectRepository.flush();
        return project.getId();
    }

    /** The project of a lead, when the member may open it. */
    @Transactional(readOnly = true)
    public Optional<ProjectLink> findForLead(UUID leadId) {
        return projectRepository
                .findByLeadId(leadId)
                .map(project -> new ProjectLink(project.getId(), project.getName()));
    }

    public record ProjectLink(UUID id, String name) {}
}
