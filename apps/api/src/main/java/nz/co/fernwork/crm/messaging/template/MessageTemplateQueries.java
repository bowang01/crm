package nz.co.fernwork.crm.messaging.template;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/** Reads templates into rows. JPQL, so the tenant and soft-delete filters apply. */
@Component
class MessageTemplateQueries {

    private static final String SELECT = """
            select new nz.co.fernwork.crm.messaging.template.MessageTemplateRow(
                template.id, template.channel, template.name, template.subject, template.body, template.bodyHtml,
                template.version)
            from MessageTemplate template""";

    private final EntityManager entityManager;

    MessageTemplateQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    Optional<MessageTemplateRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT + " where template.id = :id", MessageTemplateRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /** Sorted by name; with a channel, only that channel's templates. */
    PageResponse<MessageTemplateRow> list(Optional<MessageChannel> channel, PageParams page) {
        String where = channel.isPresent() ? " where template.channel = :channel" : "";
        var items = entityManager.createQuery(
                SELECT + where + " order by lower(template.name), template.id", MessageTemplateRow.class);
        var count =
                entityManager.createQuery("select count(template) from MessageTemplate template" + where, Long.class);
        channel.ifPresent(value -> {
            items.setParameter("channel", value);
            count.setParameter("channel", value);
        });
        return PagedQuery.page(items, count, page);
    }

    /** The display name of a user, for the word {me}. */
    Optional<String> userName(UUID userId) {
        return entityManager
                .createQuery("select account.displayName from UserAccount account where account.id = :id", String.class)
                .setParameter("id", userId)
                .getResultStream()
                .findFirst();
    }
}
