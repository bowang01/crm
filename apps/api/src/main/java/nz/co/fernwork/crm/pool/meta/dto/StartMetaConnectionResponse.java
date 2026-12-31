package nz.co.fernwork.crm.pool.meta.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** Where to send the admin to give consent on Facebook. */
public record StartMetaConnectionResponse(
        @Schema(requiredMode = REQUIRED) String authorizationUrl) {}
