package nz.co.fernwork.crm.invoicing.invoice;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface InvoiceRepository extends Repository<Invoice, UUID> {

    Invoice save(Invoice invoice);

    @Query("select invoice from Invoice invoice where invoice.id = :id")
    Optional<Invoice> findById(UUID id);

    /** The row locked for writing what Xero answered to a member's change. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select invoice from Invoice invoice where invoice.id = :id")
    Optional<Invoice> findAndLockById(UUID id);

    @Query("select invoice from Invoice invoice where invoice.requestId = :requestId")
    Optional<Invoice> findByRequestId(UUID requestId);

    /** The invoices of a project, newest first. Access is checked by the caller through the project. */
    @Query(
            "select invoice from Invoice invoice where invoice.projectId = :projectId order by invoice.createdAt desc, invoice.id desc")
    List<Invoice> findByProject(UUID projectId);

    /**
     * Invoices that Xero still has to be asked about, the longest unasked first: open ones, and those paid since
     * paidSince, because a payment can be taken back.
     */
    @Query("""
            select invoice from Invoice invoice
            where (invoice.paidAt >= :paidSince or invoice.status in (
                                     nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.DRAFT,
                                     nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.SUBMITTED,
                                     nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.AUTHORISED))
              and invoice.source = nz.co.fernwork.crm.invoicing.invoice.InvoiceSource.XERO
              and invoice.sourceInvoiceId is not null
              and exists (select 1 from Project project where project.id = invoice.projectId)
              and exists (select 1 from Customer customer where customer.id = invoice.customerId)
            order by invoice.lastSyncedAt asc nulls first, invoice.id
            """)
    List<Invoice> findOpen(Instant paidSince, Limit limit);

    /**
     * The invoices kept in Xero with these Xero ids; ids of invoices made outside the CRM find nothing. Like
     * {@link #findOpen}, not those whose project was deleted or whose customer was purged.
     */
    @Query("""
            select invoice from Invoice invoice
            where invoice.source = nz.co.fernwork.crm.invoicing.invoice.InvoiceSource.XERO
              and invoice.sourceInvoiceId in :xeroIds
              and exists (select 1 from Project project where project.id = invoice.projectId)
              and exists (select 1 from Customer customer where customer.id = invoice.customerId)
            """)
    List<Invoice> findByXeroIds(Collection<String> xeroIds);

    /** Invoices that have waited for Xero for a long time: the job was lost, or its result could not be saved. */
    @Query("""
            select invoice from Invoice invoice
            where invoice.status = nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.CREATING
              and invoice.updatedAt < :cutoff
            order by invoice.updatedAt, invoice.id
            """)
    List<Invoice> findStuck(Instant cutoff, Limit limit);

    /** What live invoices of a quote come to, excluding GST (not failed, voided or deleted ones). */
    @Query("""
            select coalesce(sum(invoice.subtotal), 0) from Invoice invoice
            where invoice.quoteId = :quoteId
              and invoice.status not in (nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.FAILED,
                                         nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.VOIDED,
                                         nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.DELETED)
            """)
    BigDecimal invoicedSubtotal(UUID quoteId);

    /**
     * Whether an invoice of the tenant already has this number, also a deleted one or one in Xero: numbers never
     * repeat. Native, so the soft-delete filter hides nothing; the tenant is written here.
     */
    @Query(value = """
            select exists(select 1 from invoices where tenant_id = :tenantId and invoice_number = :number)
            """, nativeQuery = true)
    boolean existsNumber(UUID tenantId, String number);

    /** Unpaid invoices made in the CRM whose owner still has to be told that they are overdue. */
    @Query("""
            select invoice from Invoice invoice
            where invoice.source = nz.co.fernwork.crm.invoicing.invoice.InvoiceSource.CRM
              and invoice.status = nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.AUTHORISED
              and invoice.dueDate < :today and invoice.overdueNotifiedAt is null
              and exists (select 1 from Project project where project.id = invoice.projectId)
            order by invoice.dueDate, invoice.id
            """)
    List<Invoice> findOwnOverdue(LocalDate today, Limit limit);

    /** Gives the invoices of a project to its new owner. Native. */
    @Modifying
    @Query(value = """
            update invoices set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1
            where tenant_id = :tenantId and project_id = :projectId and deleted_at is null
            """, nativeQuery = true)
    int handOverOfProject(UUID tenantId, UUID projectId, UUID newOwnerId, UUID newTeamId, Instant now);

    void flush();
}
