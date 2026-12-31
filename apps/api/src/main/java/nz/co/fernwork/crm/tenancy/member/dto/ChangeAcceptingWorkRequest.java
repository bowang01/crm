package nz.co.fernwork.crm.tenancy.member.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** false pauses automatic pool assignments to the member; true resumes them. Required, so {} changes nothing. */
public record ChangeAcceptingWorkRequest(
        @Schema(requiredMode = REQUIRED) @NotNull Boolean acceptingWork) {}
