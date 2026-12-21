package nz.co.fernwork.crm.inbox.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** How many inbox messages nobody has opened yet. */
public record InboxSummaryResponse(
        @Schema(requiredMode = REQUIRED) long unread) {}
