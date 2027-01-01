package nz.co.fernwork.crm.tenancy.team;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.member.MembershipStatus;
import nz.co.fernwork.crm.tenancy.team.dto.TeamResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages the teams of the current tenant, for admins and members who manage members (docs/domain-model.md,
 * "Members, teams and roles"). A team with members, invited and deactivated ones included, cannot be deleted.
 */
@Service
public class TeamService {

    private static final String TEAMS_TABLE = "teams";

    private final TeamRepository teamRepository;
    private final EntityManager entityManager;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;

    TeamService(
            TeamRepository teamRepository,
            EntityManager entityManager,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock) {
        this.teamRepository = teamRepository;
        this.entityManager = entityManager;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** Sorted by name, with the member counts and whether a team has no manager. */
    @Transactional(readOnly = true)
    public PageResponse<TeamResponse> list(PageParams page) {
        requireManager();
        var items =
                entityManager.createQuery("select team from Team team order by lower(team.name), team.id", Team.class);
        var count = entityManager.createQuery("select count(team) from Team team", Long.class);
        PageResponse<Team> rows = PagedQuery.page(items, count, page);
        List<UUID> ids = rows.items().stream().map(Team::getId).toList();
        Map<UUID, TeamFacts> facts = facts(ids);
        return new PageResponse<>(
                rows.items().stream()
                        .map(team -> toResponse(team, facts.getOrDefault(team.getId(), TeamFacts.EMPTY)))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    /** NAME_TAKEN when another team has the name, case ignored. */
    @Transactional
    public TeamResponse create(String name) {
        requireManager();
        if (teamRepository.existsByName(name.strip())) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        Team team = teamRepository.save(new Team(name));
        teamRepository.flush();
        return toResponse(team, TeamFacts.EMPTY);
    }

    /** CONCURRENCY_CONFLICT for an old version; NAME_TAKEN when another team has the name. */
    @Transactional
    public TeamResponse rename(UUID id, String name, int version) {
        requireManager();
        Team team = teamRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        team.checkVersion(version);
        if (teamRepository.existsByNameOtherThan(name.strip(), id)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        team.rename(name);
        teamRepository.flush();
        return toResponse(team, facts(List.of(id)).getOrDefault(id, TeamFacts.EMPTY));
    }

    /**
     * Locks the team, then counts its memberships (invited and deactivated included): IN_USE while there are any.
     * Joining a team locks it for share first, so nobody joins between the count and the delete. Goes to the audit
     * log.
     */
    @Transactional
    public void delete(UUID id) {
        CurrentMember member = requireManager();
        Team team = teamRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (facts(List.of(id)).getOrDefault(id, TeamFacts.EMPTY).members() > 0) {
            throw new CrmException(ErrorCode.IN_USE);
        }
        team.delete(clock.instant());
        teamRepository.flush();
        auditLogService.recordDelete(member.userId(), TEAMS_TABLE, id);
    }

    /**
     * The team, locked for share while a member joins it, so it is not deleted meanwhile (lock order: the membership
     * first, then its team). Empty when it does not exist in the tenant.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> lockForMember(UUID id) {
        return teamRepository.findAndLockSharedById(id).map(Team::getId);
    }

    /** A team for the development data; no checks. */
    @Transactional
    public UUID seed(String name) {
        return teamRepository.save(new Team(name)).getId();
    }

    private CurrentMember requireManager() {
        CurrentMember member = currentUser.requireMember();
        if (!member.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    /** Members of each team (any status) and its active members whose role has team scope. */
    private record TeamFacts(long members, long activeMembers, long managers) {
        static final TeamFacts EMPTY = new TeamFacts(0, 0, 0);
    }

    private Map<UUID, TeamFacts> facts(List<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return entityManager
                .createQuery(
                        "select membership.teamId, count(membership),"
                                + " sum(case when membership.status = :active then 1 else 0 end),"
                                + " sum(case when membership.status = :active and role.admin = false"
                                + " and role.scope = :team then 1 else 0 end)"
                                + " from TenantMembership membership join Role role on role.id = membership.roleId"
                                + " where membership.teamId in :ids group by membership.teamId",
                        Object[].class)
                .setParameter("active", MembershipStatus.ACTIVE)
                .setParameter("team", AccessScope.TEAM)
                .setParameter("ids", ids)
                .getResultList()
                .stream()
                .collect(Collectors.toMap(
                        row -> (UUID) row[0],
                        row -> new TeamFacts(
                                (long) row[1], ((Number) row[2]).longValue(), ((Number) row[3]).longValue())));
    }

    private static TeamResponse toResponse(Team team, TeamFacts facts) {
        return new TeamResponse(
                team.getId(),
                team.getName(),
                facts.members(),
                TeamRules.noManager(facts.activeMembers(), facts.managers()),
                team.getVersion());
    }
}
