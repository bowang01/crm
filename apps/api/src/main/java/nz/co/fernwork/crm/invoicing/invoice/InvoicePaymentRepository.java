package nz.co.fernwork.crm.invoicing.invoice;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface InvoicePaymentRepository extends Repository<InvoicePayment, UUID> {

    InvoicePayment save(InvoicePayment payment);

    @Query("select payment from InvoicePayment payment where payment.id = :id")
    Optional<InvoicePayment> findById(UUID id);

    @Query("select payment from InvoicePayment payment where payment.requestId = :requestId")
    Optional<InvoicePayment> findByRequestId(UUID requestId);

    /** Oldest first. Access is checked by the caller through the invoice. */
    @Query("""
            select payment from InvoicePayment payment where payment.invoiceId = :invoiceId
            order by payment.paidOn, payment.id
            """)
    List<InvoicePayment> findByInvoice(UUID invoiceId);
}
