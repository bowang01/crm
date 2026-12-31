package nz.co.fernwork.crm.inbox.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A conversation linked to a customer, lead or project, with the activities filed from its mail (received and sent),
 * so the record's email activities can be grouped by conversation.
 */
public record RecordConversationResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        Optional<String> subject,
        @Schema(requiredMode = REQUIRED) String outsideEmail,
        @Schema(requiredMode = REQUIRED) Instant lastMessageAt,
        @Schema(requiredMode = REQUIRED) List<UUID> activityIds) {}
