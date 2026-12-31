package nz.co.fernwork.crm.tenancy.member;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.member.dto.ManagedMemberResponse;
import nz.co.fernwork.crm.tenancy.member.dto.MemberResponse;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.ActiveMember;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.CampaignOwner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Active members of the current tenant, with their names. Every member may read them: names of
 * colleagues are shown on records (docs/domain-model.md, "Data access scope").
 */
@Component
public class MemberQueries {

    private static final String FROM = """
            from TenantMembership membership
            join UserAccount account on account.id = membership.userId
            left join Team team on team.id = membership.teamId
            where membership.status = :active and account.active = true""";

    private final EntityManager entityManager;
    private final CurrentUser currentUser;

    MemberQueries(EntityManager entityManager, CurrentUser currentUser) {
        this.entityManager = entityManager;
        this.currentUser = currentUser;
    }

    /** Sorted by name; q matches part of the name, case ignored. */
    @Transactional(readOnly = true)
    public PageResponse<MemberResponse> list(Optional<String> q, Optional<MemberReach> reach, PageParams page) {
        CurrentMember member = currentUser.requireMember();
        Optional<String> pattern = q.map(String::strip)
                .filter(text -> !text.isEmpty())
                .map(text -> "%" + escapeLike(text.toLowerCase()) + "%");
        StringBuilder where = new StringBuilder();
        pattern.ifPresent(value -> where.append(" and lower(account.displayName) like :pattern escape '\\'"));
        Limit limit = reach.map(value -> limit(member, value)).orElse(Limit.EVERYBODY);
        switch (limit) {
            case EVERYBODY -> {}
            case TEAM_AND_ME -> where.append(" and (membership.userId = :me or membership.teamId = :team)");
            case ME -> where.append(" and membership.userId = :me");
            case NOBODY -> where.append(" and 1 = 0");
        }
        boolean bindsMe = limit == Limit.TEAM_AND_ME || limit == Limit.ME;
        boolean bindsTeam = limit == Limit.TEAM_AND_ME;
        var items = entityManager.createQuery(
                "select new nz.co.fernwork.crm.tenancy.member.MemberListRow("
                        + "account.id, account.displayName, team.id, team.name, membership.acceptingWork) "
                        + FROM + where + " order by lower(account.displayName), account.id",
                MemberListRow.class);
        var count = entityManager.createQuery("select count(membership) " + FROM + where, Long.class);
        for (var query : List.of(items, count)) {
            query.setParameter("active", MembershipStatus.ACTIVE);
            pattern.ifPresent(value -> query.setParameter("pattern", value));
            if (bindsMe) {
                query.setParameter("me", member.userId());
            }
            if (bindsTeam) {
                query.setParameter("team", member.teamId().orElseThrow());
            }
        }
        PageResponse<MemberListRow> rows = PagedQuery.page(items, count, page);
        return new PageResponse<>(
                rows.items().stream().map(MemberQueries::toResponse).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    /**
     * Every member of the tenant with email, role, team and status, deactivated ones included, sorted by name. For
     * admins and members who manage members (the members list of the settings).
     */
    @Transactional(readOnly = true)
    public PageResponse<ManagedMemberResponse> listManaged(PageParams page) {
        if (!currentUser.requireMember().may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        String from = """
                 from TenantMembership membership
                join UserAccount account on account.id = membership.userId
                join Role role on role.id = membership.roleId
                left join Team team on team.id = membership.teamId""";
        var items = entityManager.createQuery(
                "select account.id, account.displayName, account.email, role.id, role.name, role.admin,"
                        + " team.id, team.name, membership.status, membership.version"
                        + from
                        + " order by lower(account.displayName), account.id",
                Object[].class);
        var count = entityManager.createQuery("select count(membership)" + from, Long.class);
        PageResponse<Object[]> rows = PagedQuery.page(items, count, page);
        return new PageResponse<>(
                rows.items().stream().map(MemberQueries::toManagedResponse).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    private static ManagedMemberResponse toManagedResponse(Object[] row) {
        Optional<MemberResponse.MemberTeamResponse> team = Optional.ofNullable((UUID) row[6])
                .map(id -> new MemberResponse.MemberTeamResponse(id, (String) row[7]));
        return new ManagedMemberResponse(
                (UUID) row[0],
                (String) row[1],
                (String) row[2],
                (UUID) row[3],
                (String) row[4],
                (boolean) row[5],
                team,
                (MembershipStatus) row[8],
                (int) row[9]);
    }

    /** The active member with this user id in the current tenant, with their team. */
    @Transactional(readOnly = true)
    public Optional<ActiveMember> findActive(UUID userId) {
        return entityManager
                .createQuery(
                        "select new nz.co.fernwork.crm.tenancy.member.MemberListRow("
                                + "account.id, account.displayName, membership.teamId, team.name,"
                                + " membership.acceptingWork) "
                                + FROM + " and membership.userId = :userId",
                        MemberListRow.class)
                .setParameter("active", MembershipStatus.ACTIVE)
                .setParameter("userId", userId)
                .getResultStream()
                .findFirst()
                .map(row -> new ActiveMember(row.userId(), Optional.ofNullable(row.teamId()), row.acceptingWork()));
    }

    /** An active member with what decides which records they may open. Admins see everything. */
    public record MemberAccessRow(UUID userId, String name, Optional<UUID> teamId, AccessScope scope) {}

    /**
     * Active members with their access scope, sorted by name; q matches part of the name. At most limit rows.
     * For choosing whom to tell about a record: only those who may open it are offered.
     */
    @Transactional(readOnly = true)
    public List<MemberAccessRow> listAccess(Optional<String> q, int limit) {
        Optional<String> pattern = q.map(String::strip)
                .filter(text -> !text.isEmpty())
                .map(text -> "%" + escapeLike(text.toLowerCase()) + "%");
        var query = entityManager.createQuery(
                "select account.id, account.displayName, membership.teamId, role.scope, role.admin"
                        + " from TenantMembership membership"
                        + " join UserAccount account on account.id = membership.userId"
                        + " join Role role on role.id = membership.roleId"
                        + " where membership.status = :active and account.active = true"
                        + pattern.map(value -> " and lower(account.displayName) like :pattern escape '\\'")
                                .orElse("")
                        + " order by lower(account.displayName), account.id",
                Object[].class);
        query.setParameter("active", MembershipStatus.ACTIVE);
        pattern.ifPresent(value -> query.setParameter("pattern", value));
        return query.setMaxResults(limit).getResultList().stream()
                .map(MemberQueries::toAccessRow)
                .toList();
    }

    /** The user ids of the active members whose role may manage settings (admins included). */
    @Transactional(readOnly = true)
    public List<UUID> settingsManagerIds() {
        return entityManager
                .createQuery(
                        "select account.id from TenantMembership membership"
                                + " join UserAccount account on account.id = membership.userId"
                                + " join Role role on role.id = membership.roleId"
                                + " where membership.status = :active and account.active = true"
                                + " and (role.admin = true or role.permissions contains :permission)"
                                + " order by account.id",
                        UUID.class)
                .setParameter("active", MembershipStatus.ACTIVE)
                .setParameter("permission", Permission.MANAGE_SETTINGS)
                .getResultList();
    }

    /** The active member with this user id, with their access scope; empty for anybody else. */
    @Transactional(readOnly = true)
    public Optional<MemberAccessRow> findAccess(UUID userId) {
        return entityManager
                .createQuery(
                        "select account.id, account.displayName, membership.teamId, role.scope, role.admin"
                                + " from TenantMembership membership"
                                + " join UserAccount account on account.id = membership.userId"
                                + " join Role role on role.id = membership.roleId"
                                + " where membership.status = :active and account.active = true"
                                + " and membership.userId = :userId",
                        Object[].class)
                .setParameter("active", MembershipStatus.ACTIVE)
                .setParameter("userId", userId)
                .getResultStream()
                .findFirst()
                .map(MemberQueries::toAccessRow);
    }

    private static MemberAccessRow toAccessRow(Object[] row) {
        AccessScope scope = (boolean) row[4] ? AccessScope.ALL : (AccessScope) row[3];
        return new MemberAccessRow((UUID) row[0], (String) row[1], Optional.ofNullable((UUID) row[2]), scope);
    }

    public Optional<CampaignOwner> campaignOwner(UUID userId) {
        return entityManager
                .createQuery("""
                select account.email, membership.teamId, role.scope, role.admin
                from TenantMembership membership
                join UserAccount account on account.id = membership.userId
                join Role role on role.id = membership.roleId
                where membership.status = :active and account.active = true
                  and membership.userId = :userId and (role.admin = true or role.permissions contains :permission)
                """, Object[].class)
                .setParameter("active", MembershipStatus.ACTIVE)
                .setParameter("permission", Permission.USE_CAMPAIGNS)
                .setParameter("userId", userId)
                .getResultStream()
                .findFirst()
                .map(row -> new CampaignOwner(
                        userId,
                        (String) row[0],
                        Optional.ofNullable((UUID) row[1]),
                        (boolean) row[3] ? AccessScope.ALL : (AccessScope) row[2]));
    }

    /** Which members a reach leaves; the same rules as CurrentMember.mayCreateFor and mayHandOverTo. */
    private enum Limit {
        EVERYBODY,
        TEAM_AND_ME,
        ME,
        NOBODY
    }

    private static Limit limit(CurrentMember member, MemberReach reach) {
        if (member.admin()) {
            return Limit.EVERYBODY;
        }
        boolean hasTeam = member.teamId().isPresent();
        return switch (reach) {
            case CREATE ->
                switch (member.createScope()) {
                    case ALL -> Limit.EVERYBODY;
                    case TEAM -> hasTeam ? Limit.TEAM_AND_ME : Limit.ME;
                    case OWN -> Limit.ME;
                };
            case HAND_OVER ->
                switch (member.handOverScope()) {
                    case ALL -> Limit.EVERYBODY;
                    case TEAM -> hasTeam ? Limit.TEAM_AND_ME : Limit.ME;
                    case NONE -> Limit.NOBODY;
                };
        };
    }

    private static MemberResponse toResponse(MemberListRow row) {
        return new MemberResponse(
                row.userId(),
                row.name(),
                Optional.ofNullable(row.teamId()).map(id -> new MemberResponse.MemberTeamResponse(id, row.teamName())),
                row.acceptingWork());
    }

    /** Makes % and _ in a search term match themselves. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
