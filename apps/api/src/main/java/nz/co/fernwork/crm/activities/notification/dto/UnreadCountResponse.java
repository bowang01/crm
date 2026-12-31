package nz.co.fernwork.crm.activities.notification.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** How many notifications the member has not read yet. */
public record UnreadCountResponse(
        @Schema(requiredMode = REQUIRED) long count) {}
