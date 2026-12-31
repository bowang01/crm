package nz.co.fernwork.crm.shared.persistence;

import jakarta.persistence.TypedQuery;
import java.util.List;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;

/** Runs a JPQL list query for one page, and its count query for the total. */
public final class PagedQuery {

    private PagedQuery() {}

    public static <T> PageResponse<T> page(TypedQuery<T> items, TypedQuery<Long> count, PageParams params) {
        List<T> rows = items.setFirstResult(params.offset())
                .setMaxResults(params.pageSize())
                .getResultList();
        return new PageResponse<>(rows, params.page(), params.pageSize(), count.getSingleResult());
    }
}
