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
        RoleSwitches switches,
        Optional<UUID> teamId) {

    /** The switches of a role on top of its scope (docs/domain-model.md, "Data access scope"). */
    public record RoleSwitches(
            boolean canUsePool,
            boolean canUseCampaigns,
            boolean canCorrectStage,
            boolean canDelete,
            boolean canManageSettings,
            boolean canManageMembers) {}

    /** Admins can do everything; other roles need the switch. */
    public boolean mayManageSettings() {
        return admin || switches.canManageSettings();
    }
}
