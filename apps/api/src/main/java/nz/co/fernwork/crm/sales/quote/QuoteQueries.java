package nz.co.fernwork.crm.sales.quote;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.quote.dto.QuoteListItemResponse;
import nz.co.fernwork.crm.sales.quote.dto.QuoteResponse.QuoteLineResponse;
import nz.co.fernwork.crm.sales.quote.dto.QuoteResponse.QuoteRefResponse;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/**
 * Reads quotes into records. JPQL, so the tenant and soft-delete filters apply. Quotes have no access-scope
 * filter: callers check that the member may open the lead first (QuoteService).
 */
@Component
class QuoteQueries {

    /** One line as JPQL selects it. */
    record LineRow(
            int lineNo,
            UUID serviceId,
            String description,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal lineTotal) {}

    private final EntityManager entityManager;

    QuoteQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Empty when the quote does not exist, was deleted, or belongs to another tenant. */
    Optional<QuoteRow> find(UUID id) {
        return entityManager
                .createQuery("""
                        select new nz.co.fernwork.crm.sales.quote.QuoteRow(
                            quote.id, quote.number, quote.title, quote.status, quote.issueDate, quote.validUntil,
                            quote.gstRate, quote.subtotal, quote.gst, quote.total, quote.note, quote.leadId,
                            quote.customerId, quote.ownerId, owner.displayName, quote.createdAt, quote.version,
                            quote.answerToken, quote.answeredAt, quote.answeredByName, quote.answerNote)
                        from Quote quote
                        left join UserAccount owner on owner.id = quote.ownerId
                        where quote.id = :id
                        """, QuoteRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    List<QuoteLineResponse> lines(UUID quoteId) {
        return entityManager.createQuery("""
                        select new nz.co.fernwork.crm.sales.quote.QuoteQueries$LineRow(
                            line.lineNo, line.serviceId, line.description, line.quantity, line.unitPrice,
                            line.lineTotal)
                        from QuoteLine line
                        where line.quoteId = :quoteId
                        order by line.lineNo
                        """, LineRow.class).setParameter("quoteId", quoteId).getResultList().stream()
                .map(line -> new QuoteLineResponse(
                        line.lineNo(),
                        Optional.ofNullable(line.serviceId()),
                        line.description(),
                        line.quantity(),
                        line.unitPrice(),
                        line.lineTotal()))
                .toList();
    }

    /** The quotes of one lead, newest first. */
    PageResponse<QuoteListItemResponse> listForLead(UUID leadId, PageParams page) {
        TypedQuery<QuoteRow> items =
                entityManager.createQuery("""
                        select new nz.co.fernwork.crm.sales.quote.QuoteRow(
                            quote.id, quote.number, quote.title, quote.status, quote.issueDate, quote.validUntil,
                            quote.gstRate, quote.subtotal, quote.gst, quote.total, quote.note, quote.leadId,
                            quote.customerId, quote.ownerId, owner.displayName, quote.createdAt, quote.version,
                            quote.answerToken, quote.answeredAt, quote.answeredByName, quote.answerNote)
                        from Quote quote
                        left join UserAccount owner on owner.id = quote.ownerId
                        where quote.leadId = :leadId
                        order by quote.createdAt desc, quote.id desc
                        """, QuoteRow.class).setParameter("leadId", leadId);
        TypedQuery<Long> count = entityManager
                .createQuery("select count(quote) from Quote quote where quote.leadId = :leadId", Long.class)
                .setParameter("leadId", leadId);
        PageResponse<QuoteRow> rows = PagedQuery.page(items, count, page);
        return new PageResponse<>(
                rows.items().stream()
                        .map(row -> new QuoteListItemResponse(
                                row.id(),
                                row.number(),
                                row.title(),
                                row.status(),
                                row.issueDate(),
                                row.validUntil(),
                                row.subtotal(),
                                row.total(),
                                owner(row),
                                row.createdAt()))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    static Optional<QuoteRefResponse> owner(QuoteRow row) {
        return Optional.ofNullable(row.ownerName()).map(name -> new QuoteRefResponse(row.ownerId(), name));
    }
}
