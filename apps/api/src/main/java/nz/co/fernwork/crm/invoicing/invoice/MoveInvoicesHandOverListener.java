package nz.co.fernwork.crm.invoicing.invoice;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.HandOverListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A handed-over project takes its invoices to the new owner, who is then the one told when an invoice is
 * overdue (docs/domain-model.md, "Handing over"). Customers and leads have no invoices of their own.
 */
@Component
class MoveInvoicesHandOverListener implements HandOverListener {

    private final InvoiceRepository invoiceRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    MoveInvoicesHandOverListener(InvoiceRepository invoiceRepository, CurrentUser currentUser, Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handedOver(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Optional<UUID> oldOwnerId,
            UUID newOwnerId,
            Optional<UUID> newTeamId,
            Optional<String> note,
            boolean announce) {
        UUID tenantId = currentUser.requireMember().tenantId();
        projectId.ifPresent(id ->
                invoiceRepository.handOverOfProject(tenantId, id, newOwnerId, newTeamId.orElse(null), clock.instant()));
    }
}
