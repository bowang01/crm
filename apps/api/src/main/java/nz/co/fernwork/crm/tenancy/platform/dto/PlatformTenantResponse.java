package nz.co.fernwork.crm.tenancy.platform.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.tenancy.tenant.TenantStatus;

/**
 * A business as the platform area shows it (docs/adr/0017): what the operator needs and nothing of its customers,
 * leads, projects or invoices.
 */
public record PlatformTenantResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,

        @Schema(requiredMode = REQUIRED) TenantStatus status,

        @Schema(requiredMode = REQUIRED) String plan,
        @Schema(requiredMode = REQUIRED) String timeZone,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        @Schema(requiredMode = REQUIRED) int activeMembers,

        @Schema(
                description = "The active members with the Admin role, the operator's contacts",
                requiredMode = REQUIRED)
        List<Admin> admins) {

    public record Admin(
            @Schema(requiredMode = REQUIRED) UUID userId,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) String email,

            @Schema(description = "False until the admin has used their set-up link", requiredMode = REQUIRED)
            boolean passwordSet) {}
}
