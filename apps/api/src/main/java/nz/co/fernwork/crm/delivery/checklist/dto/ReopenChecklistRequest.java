package nz.co.fernwork.crm.delivery.checklist.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

public record ReopenChecklistRequest(
        @Schema(requiredMode = REQUIRED) int version) {}
