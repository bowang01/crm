package nz.co.fernwork.crm.messaging.spi;

import java.util.Optional;
import java.util.UUID;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gives the messaging module the PDF of an invoice; the invoicing module implements it (docs/adr/0014). */
public interface InvoiceAttachmentSource {

    /** VALIDATION_FAILED unless it is an issued invoice made in the CRM for this project. */
    @Transactional(propagation = Propagation.MANDATORY)
    void requireSendable(UUID invoiceId, Optional<UUID> projectId);

    /** The PDF for a background job: no member, the tenant condition only. Empty when the invoice is gone. */
    @Transactional(propagation = Propagation.MANDATORY)
    Optional<InvoiceFile> render(UUID invoiceId);

    record InvoiceFile(String fileName, byte[] content) {}
}
