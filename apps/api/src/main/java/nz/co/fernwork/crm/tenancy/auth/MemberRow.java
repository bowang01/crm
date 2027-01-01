package nz.co.fernwork.crm.tenancy.auth;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.tenancy.auth.dto.SessionResponse;

/** One active membership with its tenant, role and team, as the session query selects it. */
record MemberRow(
        UUID userId,
        UUID tenantId,
        String tenantName,
        String timeZone,
        String currency,
        String locale,
        UUID roleId,
        String roleName,
        boolean admin,
        AccessScope scope,
        AccessScope createScope,
        HandOverScope handOverScope,
        Set<Permission> permissions,
        UUID membershipTeamId,
        UUID teamId,
        String teamName,
        boolean acceptingWork,
        boolean demo) {

    CurrentMember toCurrentMember() {
        // The team id of the membership itself, also when the team row is no longer visible
        return new CurrentMember(
                userId,
                tenantId,
                roleId,
                admin,
                scope,
                createScope,
                handOverScope,
                Set.copyOf(permissions),
                Optional.ofNullable(membershipTeamId));
    }

    SessionResponse.CurrentTenant toCurrentTenant() {
        // Sorted like the enum, so the answer does not change from request to request
        List<Permission> sorted = permissions.stream().sorted().toList();
        SessionResponse.Role role =
                new SessionResponse.Role(roleId, roleName, admin, scope, createScope, handOverScope, sorted);
        Optional<SessionResponse.Team> team =
                Optional.ofNullable(teamId).map(id -> new SessionResponse.Team(id, teamName));
        return new SessionResponse.CurrentTenant(
                tenantId, tenantName, timeZone, currency, locale, role, team, acceptingWork, demo);
    }
}
