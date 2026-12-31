package nz.co.fernwork.crm.calendar.connection.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** Where to send the member to give their consent. */
public record StartCalendarConnectionResponse(
        @Schema(requiredMode = REQUIRED) String authorizationUrl) {}
