package nz.co.fernwork.crm.invoicing.invoice;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.InvoiceAttachmentSource;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Attaches issued invoices to emails. */
@Component
class InvoicePdfSource implements InvoiceAttachmentSource {

    private final InvoiceRepository invoiceRepository;
    private final InvoicePdfWriter invoicePdfWriter;

    InvoicePdfSource(InvoiceRepository invoiceRepository, InvoicePdfWriter invoicePdfWriter) {
        this.invoiceRepository = invoiceRepository;
        this.invoicePdfWriter = invoicePdfWriter;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireSendable(UUID invoiceId, Optional<UUID> projectId) {
        // The caller has opened the project, and access to an invoice follows its project
        invoiceRepository
                .findById(invoiceId)
                .filter(invoice ->
                        projectId.isPresent() && invoice.getProjectId().equals(projectId))
                .filter(Invoice::sendable)
                .orElseThrow(
                        () -> new CrmException(ErrorCode.VALIDATION_FAILED, "The project has no such invoice to send"));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<InvoiceFile> render(UUID invoiceId) {
        return invoiceRepository
                .findById(invoiceId)
                .filter(Invoice::sendable)
                .map(invoice -> new InvoiceFile(invoicePdfWriter.fileName(invoice), invoicePdfWriter.write(invoice)));
    }
}
