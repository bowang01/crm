package nz.co.fernwork.crm.sales.lead;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The lead side of activities, tasks and meetings (the activities module, through sales.spi.WorkRecordService):
 * which leads the member may open, and the locks for adding work to one. Open or closed leads both take work.
 */
@Service
public class LeadWorkService {

    private final LeadRepository leadRepository;
    private final LeadQueries leadQueries;
    private final CustomerService customerService;

    LeadWorkService(LeadRepository leadRepository, LeadQueries leadQueries, CustomerService customerService) {
        this.leadRepository = leadRepository;
        this.leadQueries = leadQueries;
        this.customerService = customerService;
    }

    /** The lead within the member's access scope; empty when it does not exist or cannot be opened. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<WorkLead> find(UUID leadId) {
        return leadQueries
                .find(leadId)
                .map(row -> new WorkLead(
                        row.id(),
                        row.customerId(),
                        row.name(),
                        Optional.ofNullable(row.ownerId()),
                        Optional.ofNullable(row.teamId())));
    }

    /**
     * Locks the customer, then the lead (docs/architecture.md, "Records of one customer"). NOT_FOUND outside
     * the access scope; CONFLICT when the customer was deleted.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public WorkLead lock(UUID leadId) {
        UUID customerId =
                leadRepository.findCustomerId(leadId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        boolean customerExists = customerService.lockForLeadChange(customerId);
        Lead lead = leadRepository.findAndLockById(leadId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!customerExists) {
            throw new CrmException(ErrorCode.CONFLICT, "The customer of the lead was deleted");
        }
        return new WorkLead(lead.getId(), lead.getCustomerId(), lead.getName(), lead.getOwnerId(), lead.getTeamId());
    }

    /** A lead that work belongs to. */
    public record WorkLead(UUID id, UUID customerId, String name, Optional<UUID> ownerId, Optional<UUID> teamId) {}
}
