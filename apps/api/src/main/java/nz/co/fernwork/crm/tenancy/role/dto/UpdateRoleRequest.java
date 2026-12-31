package nz.co.fernwork.crm.tenancy.role.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.security.Permission;

/** The whole role as it should be; works from the next request of every member with it. */
public record UpdateRoleRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 100)
        String name,

        @Schema(requiredMode = REQUIRED) @NotNull AccessScope scope,

        @Schema(requiredMode = REQUIRED) @NotNull AccessScope createScope,

        @Schema(requiredMode = REQUIRED) @NotNull HandOverScope handOverScope,

        @Schema(requiredMode = REQUIRED) @NotNull @Size(max = 20)
        List<@NotNull Permission> permissions,

        @Schema(requiredMode = REQUIRED) int version) {}
