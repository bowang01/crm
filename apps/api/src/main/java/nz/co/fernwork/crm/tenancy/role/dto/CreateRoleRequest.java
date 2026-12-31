package nz.co.fernwork.crm.tenancy.role.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** A new role starts as a copy of copyFromRoleId, so only the differences need a change. */
public record CreateRoleRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 100)
        String name,

        @Schema(requiredMode = REQUIRED) @NotNull UUID copyFromRoleId) {}
