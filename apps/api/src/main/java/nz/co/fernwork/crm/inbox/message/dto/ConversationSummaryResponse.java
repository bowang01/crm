package nz.co.fernwork.crm.inbox.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse.LinkedTo;

/**
 * One conversation in an inbox list. The snippet is the start of its newest message, left out when the member may
 * not read the conversation (linked to a record they cannot open). inPool: platform mail whose enquiry still waits in
 * the pool (shared list only).
 */
public record ConversationSummaryResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String outsideEmail,
        Optional<String> outsideName,
        Optional<String> subject,
        Optional<String> snippet,
        @Schema(requiredMode = REQUIRED) Instant lastMessageAt,
        @Schema(requiredMode = REQUIRED) long unreadCount,
        Optional<LinkedTo> linkedTo,
        @Schema(requiredMode = REQUIRED) boolean inPool) {}
