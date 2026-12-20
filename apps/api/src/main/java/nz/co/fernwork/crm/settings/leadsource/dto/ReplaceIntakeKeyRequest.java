package nz.co.fernwork.crm.settings.leadsource.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** Replaces the key of the intake address; version is the one the member saw. */
public record ReplaceIntakeKeyRequest(
        @Schema(requiredMode = REQUIRED) int version) {}
