package nz.co.fernwork.crm.tenancy.auth;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.HandOverScope;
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
        boolean canUsePool,
        boolean canUseCampaigns,
        boolean canCorrectStage,
        boolean canDelete,
        boolean canManageSettings,
        boolean canManageMembers,
        boolean canUseInbox,
        boolean canCreateInvoices,
        boolean canRecordPayments,
        UUID membershipTeamId,
        UUID teamId,
        String teamName,
        boolean acceptingWork) {

    CurrentMember toCurrentMember() {
        // The team id of the membership itself, also when the team row is no longer visible
        CurrentMember.RoleSwitches switches = new CurrentMember.RoleSwitches(
                canUsePool,
                canUseCampaigns,
                canCorrectStage,
                canDelete,
                canManageSettings,
                canManageMembers,
                canUseInbox,
                canCreateInvoices,
                canRecordPayments);
        return new CurrentMember(
                userId,
                tenantId,
                roleId,
                admin,
                scope,
                createScope,
                handOverScope,
                switches,
                Optional.ofNullable(membershipTeamId));
    }

    SessionResponse.CurrentTenant toCurrentTenant() {
        SessionResponse.Role role = new SessionResponse.Role(
                roleId,
                roleName,
                admin,
                scope,
                createScope,
                handOverScope,
                canUsePool,
                canUseCampaigns,
                canCorrectStage,
                canDelete,
                canManageSettings,
                canManageMembers,
                canUseInbox,
                canCreateInvoices,
                canRecordPayments);
        Optional<SessionResponse.Team> team =
                Optional.ofNullable(teamId).map(id -> new SessionResponse.Team(id, teamName));
        return new SessionResponse.CurrentTenant(
                tenantId, tenantName, timeZone, currency, locale, role, team, acceptingWork);
    }
}
