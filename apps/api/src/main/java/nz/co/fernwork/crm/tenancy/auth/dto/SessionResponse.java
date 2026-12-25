package nz.co.fernwork.crm.tenancy.auth.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.HandOverScope;

/**
 * The signed-in user, the tenant they work in (empty until they choose one) and the tenants they
 * can switch to. Fields that are always present are marked required, so the generated client types
 * do not make them optional.
 */
public record SessionResponse(
        @Schema(requiredMode = REQUIRED) User user,
        Optional<CurrentTenant> currentTenant,
        @Schema(requiredMode = REQUIRED) List<TenantOption> tenants) {

    public record User(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String displayName,
            @Schema(requiredMode = REQUIRED) String email,

            @Schema(description = "May open the platform area (docs/adr/0017)", requiredMode = REQUIRED)
            boolean platformAdmin) {}

    public record CurrentTenant(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) String timeZone,
            @Schema(requiredMode = REQUIRED) String currency,
            @Schema(requiredMode = REQUIRED) String locale,
            @Schema(requiredMode = REQUIRED) Role role,
            Optional<Team> team,

            @Schema(description = "False: the member has paused automatic pool assignments", requiredMode = REQUIRED)
            boolean acceptingWork) {}

    /** The role in the current tenant, with what it allows. */
    public record Role(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) boolean admin,
            @Schema(requiredMode = REQUIRED) AccessScope scope,
            @Schema(requiredMode = REQUIRED) AccessScope createScope,
            @Schema(requiredMode = REQUIRED) HandOverScope handOverScope,
            @Schema(requiredMode = REQUIRED) boolean canUsePool,
            @Schema(requiredMode = REQUIRED) boolean canUseCampaigns,
            @Schema(requiredMode = REQUIRED) boolean canCorrectStage,
            @Schema(requiredMode = REQUIRED) boolean canDelete,
            @Schema(requiredMode = REQUIRED) boolean canManageSettings,
            @Schema(requiredMode = REQUIRED) boolean canManageMembers,
            @Schema(requiredMode = REQUIRED) boolean canUseInbox,
            @Schema(requiredMode = REQUIRED) boolean canCreateInvoices,
            @Schema(requiredMode = REQUIRED) boolean canRecordPayments) {}

    public record Team(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}

    public record TenantOption(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
