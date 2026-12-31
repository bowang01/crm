package nz.co.fernwork.crm.pool;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads pool enquiries into records. JPQL, so the tenant and soft-delete filters apply. There is no access
 * scope: nobody owns an enquiry, and the role switch "use the pool" is checked by PoolService.
 */
@Component
class PoolEnquiryQueries {

    private static final String SELECT_ROW = """
            select new nz.co.fernwork.crm.pool.PoolEnquiryRow(
                enquiry.id, source.id, source.name, enquiry.sourceDetail, enquiryType.id, enquiryType.name,
                enquiry.name, enquiry.companyName, enquiry.phone, enquiry.email, enquiry.message,
                enquiry.privacyNoticeStatus, enquiry.status, enquiry.createdAt, enquiry.version,
                enquiry.consentEmail, enquiry.consentSms, enquiry.conversationId)
            """;

    /** Inner join on the source: one in use cannot be deleted, so every enquiry has its source row. */
    private static final String FROM = """
            from PoolEnquiry enquiry
            join LeadSource source on source.id = enquiry.sourceId
            left join EnquiryType enquiryType on enquiryType.id = enquiry.enquiryTypeId
            """;

    private final EntityManager entityManager;

    PoolEnquiryQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Filters of the pool list; all are combined. */
    record Filter(Optional<String> q, Optional<UUID> sourceId, Optional<UUID> enquiryTypeId) {}

    /** The open enquiries, the newest first. */
    @Transactional(readOnly = true)
    PageResponse<PoolEnquiryRow> listOpen(Filter filter, PageParams page) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> parameters = new HashMap<>();
        conditions.add("enquiry.status = :status");
        parameters.put("status", PoolEnquiryStatus.OPEN);
        filter.q().map(String::strip).filter(text -> !text.isEmpty()).ifPresent(text -> {
            String digits = text.replaceAll("\\D", "");
            String condition = "lower(enquiry.name) like :pattern escape '\\'"
                    + " or lower(enquiry.companyName) like :pattern escape '\\'"
                    + " or lower(enquiry.email) like :pattern escape '\\'"
                    + " or lower(enquiry.message) like :pattern escape '\\'";
            if (digits.length() >= 3) {
                condition += " or cast(function('regexp_replace', enquiry.phone, '[^0-9]', '', 'g') as String)"
                        + " like :digits";
                parameters.put("digits", "%" + digits + "%");
            }
            conditions.add("(" + condition + ")");
            parameters.put("pattern", "%" + escapeLike(text.toLowerCase()) + "%");
        });
        filter.sourceId().ifPresent(value -> {
            conditions.add("enquiry.sourceId = :sourceId");
            parameters.put("sourceId", value);
        });
        filter.enquiryTypeId().ifPresent(value -> {
            conditions.add("enquiry.enquiryTypeId = :enquiryTypeId");
            parameters.put("enquiryTypeId", value);
        });
        String where = " where " + String.join(" and ", conditions);
        TypedQuery<PoolEnquiryRow> items = entityManager.createQuery(
                SELECT_ROW + FROM + where + " order by enquiry.createdAt desc, enquiry.id desc", PoolEnquiryRow.class);
        TypedQuery<Long> count = entityManager.createQuery("select count(enquiry) " + FROM + where, Long.class);
        parameters.forEach((name, value) -> {
            items.setParameter(name, value);
            count.setParameter(name, value);
        });
        return PagedQuery.page(items, count, page);
    }

    /** Empty when it does not exist or was deleted. Taken and discarded enquiries are found too. */
    @Transactional(readOnly = true)
    Optional<PoolEnquiryRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT_ROW + FROM + " where enquiry.id = :id", PoolEnquiryRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /** Which of these conversations have an open enquiry. */
    @Transactional(readOnly = true)
    Set<UUID> openConversations(Collection<UUID> conversationIds) {
        return Set.copyOf(entityManager
                .createQuery(
                        "select enquiry.conversationId from PoolEnquiry enquiry"
                                + " where enquiry.status = :status and enquiry.conversationId in :ids",
                        UUID.class)
                .setParameter("status", PoolEnquiryStatus.OPEN)
                .setParameter("ids", conversationIds)
                .getResultList());
    }

    @Transactional(readOnly = true)
    long countOpen() {
        return entityManager
                .createQuery(
                        "select count(enquiry) from PoolEnquiry enquiry where enquiry.status = :status", Long.class)
                .setParameter("status", PoolEnquiryStatus.OPEN)
                .getSingleResult();
    }

    /** Makes % and _ in a search term match themselves. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
