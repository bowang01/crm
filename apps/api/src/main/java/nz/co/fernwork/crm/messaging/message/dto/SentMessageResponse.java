package nz.co.fernwork.crm.messaging.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.message.SentMessageStatus;
import nz.co.fernwork.crm.messaging.template.MessageChannel;

/** An email or SMS sent from a record, with its delivery state. */
public record SentMessageResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) MessageChannel channel,
        @Schema(requiredMode = REQUIRED) String to,
        Optional<String> subject,
        @Schema(requiredMode = REQUIRED) String body,
        Optional<UUID> quoteId,
        Optional<UUID> invoiceId,
        @Schema(requiredMode = REQUIRED) SentMessageStatus status,
        Optional<String> errorCode,
        Optional<SenderResponse> sender,
        Optional<Instant> sentAt,
        @Schema(requiredMode = REQUIRED) Instant createdAt) {

    /** The member who sent it. */
    public record SenderResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
