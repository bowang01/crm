package nz.co.fernwork.crm.campaigns.segment;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/** Lists the segments of the tenant by name. JPQL, so the tenant and soft-delete filters apply. */
@Component
class SegmentQueries {

    private final EntityManager entityManager;

    SegmentQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    PageResponse<Segment> list(PageParams page, Optional<String> q) {
        String where = q.isPresent() ? " where lower(segment.name) like lower(:pattern) escape '!'" : "";
        var items = entityManager.createQuery(
                "select segment from Segment segment" + where + " order by lower(segment.name), segment.id",
                Segment.class);
        var count = entityManager.createQuery("select count(segment) from Segment segment" + where, Long.class);
        q.ifPresent(value -> {
            String pattern =
                    "%" + value.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            items.setParameter("pattern", pattern);
            count.setParameter("pattern", pattern);
        });
        return PagedQuery.page(items, count, page);
    }
}
