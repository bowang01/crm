package nz.co.fernwork.crm.tenancy.member.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Who gets the member's open work; version is that of the membership as the list showed it. */
public record DeactivateMemberRequest(
        @Schema(description = "An active member other than the one deactivated", requiredMode = REQUIRED) @NotNull
        UUID successorId,

        @Schema(requiredMode = REQUIRED) int version) {}
