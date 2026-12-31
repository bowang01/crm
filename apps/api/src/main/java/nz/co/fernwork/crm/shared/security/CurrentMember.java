package nz.co.fernwork.crm.shared.security;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The signed-in user inside the current tenant: their membership, role, its permissions and team. */
public record CurrentMember(
        UUID userId,
        UUID tenantId,
        UUID roleId,
        boolean admin,
        AccessScope scope,
        AccessScope createScope,
        HandOverScope handOverScope,
        Set<Permission> permissions,
        Optional<UUID> teamId) {

    public CurrentMember {
        permissions = Set.copyOf(permissions);
    }

    /** Whether the role opens this feature block: admins always, other roles when they have the permission. */
    public boolean may(Permission permission) {
        return admin || permissions.contains(permission);
    }

    /**
     * Whether the member may create records for this colleague (the role's "create for" reach): ALL for
     * anybody, TEAM for their own team, OWN only for themselves. Without a team, TEAM is only themselves.
     */
    public boolean mayCreateFor(UUID colleagueId, Optional<UUID> colleagueTeamId) {
        if (admin || colleagueId.equals(userId) || createScope == AccessScope.ALL) {
            return true;
        }
        return createScope == AccessScope.TEAM && teamId.isPresent() && teamId.equals(colleagueTeamId);
    }

    /**
     * Whether the member may hand work over to this colleague (the role's "hand over to" reach): NONE to
     * nobody, TEAM to their own team (themselves included), ALL to anybody. Admins reach anybody.
     */
    public boolean mayHandOverTo(UUID colleagueId, Optional<UUID> colleagueTeamId) {
        if (admin) {
            return true;
        }
        return switch (handOverScope) {
            case NONE -> false;
            case ALL -> true;
            case TEAM -> colleagueId.equals(userId) || (teamId.isPresent() && teamId.equals(colleagueTeamId));
        };
    }
}
