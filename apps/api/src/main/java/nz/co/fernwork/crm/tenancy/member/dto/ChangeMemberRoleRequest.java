package nz.co.fernwork.crm.tenancy.member.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** The role the member gets; version is that of the membership as the list showed it. */
public record ChangeMemberRoleRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID roleId,
        @Schema(requiredMode = REQUIRED) int version) {}
