package nz.co.fernwork.crm.campaigns.campaign;

import jakarta.persistence.EntityManager;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.campaign.dto.CampaignRecipientResponse;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class CampaignQueries {
    private final EntityManager entityManager;
    private final JdbcClient jdbcClient;

    CampaignQueries(EntityManager entityManager, JdbcClient jdbcClient) {
        this.entityManager = entityManager;
        this.jdbcClient = jdbcClient;
    }

    PageResponse<Campaign> list(PageParams page) {
        return PagedQuery.page(
                entityManager.createQuery(
                        "select c from Campaign c order by c.createdAt desc, c.id desc", Campaign.class),
                entityManager.createQuery("select count(c) from Campaign c", Long.class),
                page);
    }

    PageResponse<CampaignRecipientResponse> recipients(UUID campaignId, CurrentMember member, PageParams page) {
        PageResponse<CampaignRecipient> rows = PagedQuery.page(
                entityManager.createQuery("""
                        select r from CampaignRecipient r where r.campaignId = :id
                        order by r.sendAt desc, r.id
                        """, CampaignRecipient.class).setParameter("id", campaignId),
                entityManager
                        .createQuery("select count(r) from CampaignRecipient r where r.campaignId = :id", Long.class)
                        .setParameter("id", campaignId),
                page);
        if (rows.items().isEmpty()) {
            return new PageResponse<>(List.of(), rows.page(), rows.pageSize(), rows.total());
        }
        // A campaign and its customers can have different owners. Check the caller's customer scope before
        // showing the saved address, including when a customer has moved out of scope since the send.
        var visible = new HashSet<>(jdbcClient
                .sql("""
                select id from customers where tenant_id = :tenant and deleted_at is null and id in (:ids)
                  and (:all or owner_id is null or owner_id = :member or team_id = :team)
                """)
                .param("tenant", member.tenantId())
                .param(
                        "ids",
                        rows.items().stream()
                                .map(CampaignRecipient::customerId)
                                .distinct()
                                .toList())
                .param("all", member.admin() || member.scope() == AccessScope.ALL)
                .param("member", member.userId())
                .param(
                        "team",
                        member.teamId()
                                .filter(team -> member.scope() == AccessScope.TEAM)
                                .orElse(new UUID(0, 0)))
                .query(UUID.class)
                .list());
        return new PageResponse<>(
                rows.items().stream()
                        .map(row -> new CampaignRecipientResponse(
                                row.getId(),
                                row.sendAt(),
                                Optional.of(row.address()).filter(address -> visible.contains(row.customerId())),
                                row.status(),
                                row.errorCode(),
                                row.sentAt()))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }
}
