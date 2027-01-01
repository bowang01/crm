package nz.co.fernwork.crm.tenancy.team.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateTeamRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 100)
        String name) {}
