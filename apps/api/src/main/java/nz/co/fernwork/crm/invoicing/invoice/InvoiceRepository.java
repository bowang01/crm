package nz.co.fernwork.crm.invoicing.invoice;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface InvoiceRepository extends Repository<Invoice, UUID> {

    Invoice save(Invoice invoice);

    @Query("select invoice from Invoice invoice where invoice.id = :id")
    Optional<Invoice> findById(UUID id);

    /** The invoices of a project, newest first. Access is checked by the caller through the project. */
    @Query(
            "select invoice from Invoice invoice where invoice.projectId = :projectId order by invoice.createdAt desc, invoice.id desc")
    List<Invoice> findByProject(UUID projectId);

    /** Invoices that Xero still has to be asked about, the longest unasked first. */
    @Query("""
            select invoice from Invoice invoice
            where invoice.status in (nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.DRAFT,
                                     nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.SUBMITTED,
                                     nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.AUTHORISED)
              and invoice.xeroInvoiceId is not null
              and exists (select 1 from Project project where project.id = invoice.projectId)
              and exists (select 1 from Customer customer where customer.id = invoice.customerId)
            order by invoice.lastSyncedAt asc nulls first, invoice.id
            """)
    List<Invoice> findOpen(Limit limit);

    /** Invoices that have waited for Xero for a long time: the job was lost, or its result could not be saved. */
    @Query("""
            select invoice from Invoice invoice
            where invoice.status = nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.CREATING
              and invoice.updatedAt < :cutoff
            order by invoice.updatedAt, invoice.id
            """)
    List<Invoice> findStuck(Instant cutoff, Limit limit);

    /** The share of a quote that live invoices already cover (not failed, voided or deleted ones). */
    @Query("""
            select coalesce(sum(invoice.sharePercent), 0) from Invoice invoice
            where invoice.quoteId = :quoteId
              and invoice.status not in (nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.FAILED,
                                         nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.VOIDED,
                                         nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.DELETED)
            """)
    BigDecimal invoicedShare(UUID quoteId);

    void flush();
}
