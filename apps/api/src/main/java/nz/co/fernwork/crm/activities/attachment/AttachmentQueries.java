package nz.co.fernwork.crm.activities.attachment;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/**
 * Reads attachments into rows. JPQL, so the tenant and soft-delete filters apply. Attachments have no
 * access-scope filter: callers check that the member may open the record first (AttachmentService).
 */
@Component
class AttachmentQueries {

    private static final String SELECT = """
            select new nz.co.fernwork.crm.activities.attachment.AttachmentRow(
                attachment.id, attachment.fileName, attachment.contentType, attachment.sizeBytes,
                attachment.thumbnailKey, attachment.customerId, attachment.leadId, attachment.projectId,
                attachment.ownerId, owner.displayName, attachment.createdAt, attachment.version)
            from Attachment attachment
            left join UserAccount owner on owner.id = attachment.ownerId
            """;

    private final EntityManager entityManager;

    AttachmentQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    Optional<AttachmentRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT + " where attachment.id = :id", AttachmentRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /** The attachments of a customer that belong to no lead or project, newest first. */
    PageResponse<AttachmentRow> listForCustomer(UUID customerId, PageParams page) {
        return list(
                "attachment.customerId = :id and attachment.leadId is null and attachment.projectId is null",
                customerId,
                page);
    }

    PageResponse<AttachmentRow> listForLead(UUID leadId, PageParams page) {
        return list("attachment.leadId = :id", leadId, page);
    }

    /** Those of the project, and those of its lead from before it was won. */
    PageResponse<AttachmentRow> listForProject(UUID projectId, PageParams page) {
        return list("attachment.projectId = :id", projectId, page);
    }

    private PageResponse<AttachmentRow> list(String condition, UUID id, PageParams page) {
        TypedQuery<AttachmentRow> items = entityManager
                .createQuery(
                        SELECT + " where " + condition + " order by attachment.createdAt desc, attachment.id desc",
                        AttachmentRow.class)
                .setParameter("id", id);
        TypedQuery<Long> count = entityManager
                .createQuery("select count(attachment) from Attachment attachment where " + condition, Long.class)
                .setParameter("id", id);
        return PagedQuery.page(items, count, page);
    }
}
