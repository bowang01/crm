package nz.co.fernwork.crm.sales.customer;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.dto.CustomerListItemResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse.CustomerRefResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse.CustomerSourceResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse.CustomerStageResponse;
import nz.co.fernwork.crm.shared.persistence.OwnedEntity;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.SortDirection;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.hibernate.Session;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads customers into records. JPQL, so the tenant, soft-delete and access-scope filters apply; names of
 * the owner, team, status, source and enquiry type come from the tables of other modules, read only.
 */
@Component
class CustomerQueries {

    private static final String SELECT_ROW = """
            select new nz.co.fernwork.crm.sales.customer.CustomerRow(
                customer.id, customer.name, customer.companyName, customer.jobTitle, customer.phone, customer.email,
                customer.addressLine1, customer.addressLine2, customer.suburb, customer.city, customer.postcode,
                customer.countryCode, stage.id, stage.name, stage.color, enquiryType.id, enquiryType.name,
                source.id, source.name, source.thirdParty, customer.sourceDetail, customer.privacyNoticeStatus,
                customer.privacyNotifiedAt, customer.emailConsent, customer.smsConsent, customer.remark, customer.ownerId, owner.displayName, customer.teamId, team.name,
                customer.createdAt, customer.updatedAt, customer.version)
            """;

    /** The source is optional; one in use cannot be deleted (only hidden). */
    private static final String FROM = """
            from Customer customer
            left join LeadSource source on source.id = customer.sourceId
            left join LifecycleStage stage on stage.id = customer.stageId
            left join EnquiryType enquiryType on enquiryType.id = customer.enquiryTypeId
            left join UserAccount owner on owner.id = customer.ownerId
            left join Team team on team.id = customer.teamId
            """;

    private final EntityManager entityManager;

    CustomerQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Empty when the customer does not exist, was deleted, or is outside the tenant or the access scope. */
    @Transactional(readOnly = true)
    Optional<CustomerResponse> find(UUID id) {
        return entityManager
                .createQuery(SELECT_ROW + FROM + " where customer.id = :id", CustomerRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst()
                .map(CustomerQueries::toResponse);
    }

    /**
     * The customer just created or handed over in this transaction, read without the access-scope filter:
     * a member may give a customer to a colleague whose records they cannot open (role "create for" or
     * "hand over to" wider than its scope). The reviewed exception "answering a create or hand-over" of
     * docs/architecture.md.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    CustomerResponse findAfterOwnerChange(UUID id) {
        Session session = entityManager.unwrap(Session.class);
        session.disableFilter(OwnedEntity.ACCESS_SCOPE_FILTER);
        try {
            return find(id).orElseThrow();
        } finally {
            // Enabled again with the parameters of the current member (AccessScopeParameters)
            session.enableFilter(OwnedEntity.ACCESS_SCOPE_FILTER);
        }
    }

    @Transactional(readOnly = true)
    PageResponse<CustomerListItemResponse> list(
            CustomerListFilter filter, CustomerSort sort, SortDirection direction, PageParams page) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> parameters = new HashMap<>();
        filter.q().map(String::strip).filter(text -> !text.isEmpty()).ifPresent(text -> {
            String digits = text.replaceAll("\\D", "");
            String condition = "lower(customer.name) like :pattern escape '\\'"
                    + " or lower(customer.companyName) like :pattern escape '\\'"
                    + " or lower(customer.email) like :pattern escape '\\'";
            if (digits.length() >= 3) {
                condition += " or cast(function('regexp_replace', customer.phone, '[^0-9]', '', 'g') as String)"
                        + " like :digits";
                parameters.put("digits", "%" + digits + "%");
            }
            conditions.add("(" + condition + ")");
            parameters.put("pattern", "%" + escapeLike(text.toLowerCase()) + "%");
        });
        filter.stageId().ifPresent(value -> {
            conditions.add("customer.stageId = :stageId");
            parameters.put("stageId", value);
        });
        filter.enquiryOnly()
                .ifPresent(
                        value -> conditions.add(value ? "customer.ownerId is null" : "customer.ownerId is not null"));
        filter.sourceId().ifPresent(value -> {
            conditions.add("customer.sourceId = :sourceId");
            parameters.put("sourceId", value);
        });
        filter.ownerId().ifPresent(value -> {
            conditions.add("customer.ownerId = :ownerId");
            parameters.put("ownerId", value);
        });
        String where = conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);

        TypedQuery<CustomerRow> items =
                entityManager.createQuery(SELECT_ROW + FROM + where + orderBy(sort, direction), CustomerRow.class);
        TypedQuery<Long> count = entityManager.createQuery("select count(customer) " + FROM + where, Long.class);
        parameters.forEach((name, value) -> {
            items.setParameter(name, value);
            count.setParameter(name, value);
        });
        PageResponse<CustomerRow> rows = PagedQuery.page(items, count, page);
        return new PageResponse<>(
                rows.items().stream().map(CustomerQueries::toListItem).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    /** The consent changes of one customer, newest first. The caller checked that the member may open it. */
    @Transactional(readOnly = true)
    PageResponse<ConsentChangeRow> consentChanges(UUID customerId, PageParams page) {
        String from = " from MarketingConsentChange change";
        String where = " where change.customerId = :customerId";
        TypedQuery<ConsentChangeRow> items = entityManager.createQuery(
                "select new nz.co.fernwork.crm.sales.customer.ConsentChangeRow(change.id, change.channel,"
                        + " change.consent, change.origin, member.displayName, change.createdAt)" + from
                        + " left join UserAccount member on member.id = change.createdById" + where
                        + " order by change.createdAt desc, change.id desc",
                ConsentChangeRow.class);
        TypedQuery<Long> count = entityManager.createQuery("select count(change)" + from + where, Long.class);
        items.setParameter("customerId", customerId);
        count.setParameter("customerId", customerId);
        return PagedQuery.page(items, count, page);
    }

    /** Empty values sort last in both directions; the id breaks ties, so pages never overlap. */
    private static String orderBy(CustomerSort sort, SortDirection direction) {
        String dir = direction == SortDirection.DESC ? " desc" : " asc";
        return switch (sort) {
            case NAME -> " order by lower(customer.name)" + dir + ", customer.id" + dir;
            case COMPANY ->
                " order by lower(customer.companyName)" + dir + " nulls last, lower(customer.name)" + dir
                        + ", customer.id" + dir;
            case CREATED -> " order by customer.createdAt" + dir + ", customer.id" + dir;
        };
    }

    private static CustomerResponse toResponse(CustomerRow row) {
        return new CustomerResponse(
                row.id(),
                row.name(),
                Optional.ofNullable(row.companyName()),
                Optional.ofNullable(row.jobTitle()),
                Optional.ofNullable(row.phone()),
                Optional.ofNullable(row.email()),
                Optional.ofNullable(row.addressLine1()),
                Optional.ofNullable(row.addressLine2()),
                Optional.ofNullable(row.suburb()),
                Optional.ofNullable(row.city()),
                Optional.ofNullable(row.postcode()),
                row.countryCode(),
                row.ownerId() == null,
                stage(row),
                ref(row.enquiryTypeId(), row.enquiryTypeName()),
                source(row),
                Optional.ofNullable(row.sourceDetail()),
                row.privacyNoticeStatus(),
                Optional.ofNullable(row.privacyNotifiedAt()),
                Optional.ofNullable(row.emailConsent()),
                Optional.ofNullable(row.smsConsent()),
                Optional.ofNullable(row.remark()),
                ref(row.ownerId(), row.ownerName()),
                ref(row.teamId(), row.teamName()),
                row.createdAt(),
                row.updatedAt(),
                row.version());
    }

    private static CustomerListItemResponse toListItem(CustomerRow row) {
        return new CustomerListItemResponse(
                row.id(),
                row.name(),
                Optional.ofNullable(row.companyName()),
                Optional.ofNullable(row.jobTitle()),
                Optional.ofNullable(row.phone()),
                Optional.ofNullable(row.email()),
                row.ownerId() == null,
                stage(row),
                source(row),
                row.privacyNoticeStatus(),
                ref(row.ownerId(), row.ownerName()),
                row.createdAt());
    }

    private static Optional<CustomerStageResponse> stage(CustomerRow row) {
        return Optional.ofNullable(row.stageId())
                .map(id -> new CustomerStageResponse(id, row.stageName(), row.stageColor()));
    }

    private static Optional<CustomerSourceResponse> source(CustomerRow row) {
        return Optional.ofNullable(row.sourceId())
                .map(id -> new CustomerSourceResponse(id, row.sourceName(), row.sourceThirdParty()));
    }

    /** A link whose row is not visible (e.g. a deleted team) has an id but no name, and is left out. */
    private static Optional<CustomerRefResponse> ref(UUID id, String name) {
        return id == null || name == null ? Optional.empty() : Optional.of(new CustomerRefResponse(id, name));
    }

    /** Makes % and _ in a search term match themselves. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
