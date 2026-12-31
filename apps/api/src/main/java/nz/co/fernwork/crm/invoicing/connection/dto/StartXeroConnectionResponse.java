package nz.co.fernwork.crm.invoicing.connection.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** Where to send the admin to give consent. */
public record StartXeroConnectionResponse(
        @Schema(requiredMode = REQUIRED) String authorizationUrl) {}
