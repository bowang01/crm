package nz.co.fernwork.crm.shared.security;

import java.util.Optional;
import java.util.UUID;

/** The signed-in user inside the current tenant: their membership, role, role switches and team. */
public record CurrentMember(
        UUID userId,
        UUID tenantId,
        UUID roleId,
        boolean admin,
        AccessScope scope,
        AccessScope createScope,
        HandOverScope handOverScope,
        RoleSwitches switches,
        Optional<UUID> teamId) {

    /** The switches of a role on top of its scope (docs/domain-model.md, "Data access scope"). */
    public record RoleSwitches(
            boolean canUsePool,
            boolean canUseCampaigns,
            boolean canCorrectStage,
            boolean canDelete,
            boolean canManageSettings,
            boolean canManageMembers,
            boolean canUseInbox,
            boolean canCreateInvoices,
            boolean canRecordPayments) {}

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

    /** Admins can do everything; other roles need the switch. */
    public boolean mayManageSettings() {
        return admin || switches.canManageSettings();
    }

    /** The pool of enquiries: admins always, other roles with the switch "use the pool". */
    public boolean mayUsePool() {
        return admin || switches.canUsePool();
    }

    /** Managing members (for now: pausing their automatic pool assignments): admins always, others with the switch. */
    public boolean mayManageMembers() {
        return admin || switches.canManageMembers();
    }

    /** Segments and campaigns: admins always, other roles with the switch "use campaigns". */
    public boolean mayUseCampaigns() {
        return admin || switches.canUseCampaigns();
    }

    /** The inbox of received mail: admins always, other roles with the switch "use the inbox". */
    public boolean mayUseInbox() {
        return admin || switches.canUseInbox();
    }

    /** Making invoices in Xero from a project: admins always, other roles with the switch "create invoices". */
    public boolean mayCreateInvoices() {
        return admin || switches.canCreateInvoices();
    }

    /** Booking payments on invoices in Xero: admins always, other roles with the switch "record payments". */
    public boolean mayRecordPayments() {
        return admin || switches.canRecordPayments();
    }

    /** Correcting a lead stage: admins always, other roles with the switch "correct". */
    public boolean mayCorrectStage() {
        return admin || switches.canCorrectStage();
    }

    /** Deleting leads and customers: admins always, other roles with the switch "delete". */
    public boolean mayDelete() {
        return admin || switches.canDelete();
    }
}
