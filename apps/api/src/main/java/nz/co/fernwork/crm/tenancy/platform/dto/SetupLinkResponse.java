package nz.co.fernwork.crm.tenancy.platform.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** A new set-up link for the admin of a business who has no password yet; shown once, not stored. */
public record SetupLinkResponse(
        @Schema(requiredMode = REQUIRED) String setupToken) {}
