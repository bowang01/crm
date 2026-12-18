package nz.co.fernwork.crm.settings.serviceitem;

import jakarta.persistence.EntityManager;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/** Read-only queries of the price list; the tenant condition and the soft-delete filter apply. */
@Component
class ServiceItemQueries {

    private static final String SELECT_ROW = """
            select new nz.co.fernwork.crm.settings.serviceitem.ServiceItemRow(
                service.id, service.name, service.unit, service.unitPrice, service.active, service.version)
            from ServiceItem service""";

    private final EntityManager entityManager;

    ServiceItemQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * Sorted by name; with active given, only the shown or only the hidden ones; with search given, only
     * names that contain it (case ignored, % and _ taken literally).
     */
    PageResponse<ServiceItemRow> list(Optional<Boolean> active, Optional<String> search, PageParams page) {
        Optional<String> pattern =
                search.map(String::strip).filter(text -> !text.isEmpty()).map(ServiceItemQueries::containsPattern);
        StringBuilder where = new StringBuilder(" where 1 = 1");
        active.ifPresent(value -> where.append(" and service.active = :active"));
        pattern.ifPresent(value -> where.append(" and lower(service.name) like :pattern escape '\\'"));
        var items = entityManager.createQuery(
                SELECT_ROW + where + " order by lower(service.name), service.id", ServiceItemRow.class);
        var count = entityManager.createQuery("select count(service) from ServiceItem service" + where, Long.class);
        active.ifPresent(value -> {
            items.setParameter("active", value);
            count.setParameter("active", value);
        });
        pattern.ifPresent(value -> {
            items.setParameter("pattern", value);
            count.setParameter("pattern", value);
        });
        return PagedQuery.page(items, count, page);
    }

    ServiceItemRow findRow(UUID id) {
        return entityManager
                .createQuery(SELECT_ROW + " where service.id = :id", ServiceItemRow.class)
                .setParameter("id", id)
                .getSingleResult();
    }

    /** A LIKE pattern for names that contain the text. */
    private static String containsPattern(String text) {
        String escaped = text.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
