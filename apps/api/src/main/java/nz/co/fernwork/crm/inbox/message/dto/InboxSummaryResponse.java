package nz.co.fernwork.crm.inbox.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** How many inbox messages nobody has opened yet. */
public record InboxSummaryResponse(
        @Schema(requiredMode = REQUIRED) long unread,

        @Schema(
                requiredMode = REQUIRED,
                description =
                        "Shared conversations with received mail that nobody linked yet; 0 without the inbox switch")
        long unhandledShared) {}
