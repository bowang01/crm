package nz.co.fernwork.crm.invoicing.invoice;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who may open an invoice: whoever may open its project. An issued invoice made in the CRM has to be kept for
 * the tax records, so admins can also open one whose project or customer was deleted (docs/adr/0014).
 */
@Component
class InvoiceAccess {

    private final InvoiceRepository invoiceRepository;
    private final WorkRecordService workRecordService;
    private final CurrentUser currentUser;

    InvoiceAccess(InvoiceRepository invoiceRepository, WorkRecordService workRecordService, CurrentUser currentUser) {
        this.invoiceRepository = invoiceRepository;
        this.workRecordService = workRecordService;
        this.currentUser = currentUser;
    }

    /** NOT_FOUND unless the member may open it. */
    @Transactional(propagation = Propagation.MANDATORY)
    Invoice open(UUID id) {
        return check(invoiceRepository.findById(id));
    }

    /** The same with the row locked. */
    @Transactional(propagation = Propagation.MANDATORY)
    Invoice lock(UUID id) {
        return check(invoiceRepository.findAndLockById(id));
    }

    private Invoice check(Optional<Invoice> invoice) {
        return invoice.filter(this::mayOpen).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private boolean mayOpen(Invoice invoice) {
        if (invoice.keptForRecords() && currentUser.requireMember().admin()) {
            return true;
        }
        return invoice.getProjectId().isPresent()
                && invoice.getCustomerId().isPresent()
                && workRecordService.mayOpen(invoice.getCustomerId().get(), Optional.empty(), invoice.getProjectId());
    }
}
