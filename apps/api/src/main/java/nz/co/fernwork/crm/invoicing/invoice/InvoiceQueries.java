package nz.co.fernwork.crm.invoicing.invoice;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The invoices of all projects the member may open. An invoice has no scope filter of its own: the filters of
 * its project apply to the join, so without a project the member may not see the invoice either. Only admins also get
 * the issued invoices made in the CRM whose project was deleted (docs/adr/0014).
 */
@Component
class InvoiceQueries {

    private static final String FROM = """
             from Invoice invoice
            left join Project project on project.id = invoice.projectId
            where (project.id is not null
                   or (:admin = true
                       and invoice.source = nz.co.fernwork.crm.invoicing.invoice.InvoiceSource.CRM
                       and invoice.status in (nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.AUTHORISED,
                                              nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.PAID,
                                              nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus.VOIDED)))
            """;

    /** projectName is null when the project was deleted. */
    record Row(Invoice invoice, String projectName) {}

    private final EntityManager entityManager;

    InvoiceQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Newest first; all but the deleted ones without a status. */
    @Transactional(readOnly = true)
    PageResponse<Row> list(Optional<InvoiceStatus> status, boolean admin, PageParams page) {
        String where = status.isPresent() ? " and invoice.status = :status" : " and invoice.status <> :deleted";
        TypedQuery<Row> items = entityManager.createQuery(
                "select new nz.co.fernwork.crm.invoicing.invoice.InvoiceQueries$Row(invoice, project.name)" + FROM
                        + where + " order by invoice.createdAt desc, invoice.id desc",
                Row.class);
        TypedQuery<Long> count = entityManager.createQuery("select count(invoice)" + FROM + where, Long.class);
        String name = status.isPresent() ? "status" : "deleted";
        InvoiceStatus value = status.orElse(InvoiceStatus.DELETED);
        items.setParameter(name, value).setParameter("admin", admin);
        count.setParameter(name, value).setParameter("admin", admin);
        return PagedQuery.page(items, count, page);
    }

    @Transactional(readOnly = true)
    Map<InvoiceStatus, Long> counts(boolean admin) {
        Map<InvoiceStatus, Long> counts = new EnumMap<>(InvoiceStatus.class);
        entityManager
                .createQuery(
                        "select invoice.status, count(invoice)" + FROM + " group by invoice.status", Object[].class)
                .setParameter("admin", admin)
                .getResultList()
                .forEach(row -> counts.put((InvoiceStatus) row[0], (Long) row[1]));
        return counts;
    }
}
