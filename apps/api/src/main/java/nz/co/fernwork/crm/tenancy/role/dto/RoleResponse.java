package nz.co.fernwork.crm.tenancy.role.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.security.Permission;

/** A role with its reaches and permissions. memberCount counts its memberships, deactivated ones included. */
public record RoleResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,

        @Schema(description = "The fixed Admin role: may do everything, cannot be changed", requiredMode = REQUIRED)
        boolean admin,

        @Schema(requiredMode = REQUIRED) AccessScope scope,
        @Schema(requiredMode = REQUIRED) AccessScope createScope,
        @Schema(requiredMode = REQUIRED) HandOverScope handOverScope,

        @Schema(description = "Empty for Admin, which may do everything", requiredMode = REQUIRED)
        List<Permission> permissions,

        @Schema(requiredMode = REQUIRED) long memberCount,
        @Schema(requiredMode = REQUIRED) int version) {}
