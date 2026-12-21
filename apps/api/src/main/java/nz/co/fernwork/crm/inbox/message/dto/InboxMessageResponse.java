package nz.co.fernwork.crm.inbox.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A message in the inbox. The list gives a short start of the text (snippet); the detail gives the whole text
 * as plain text, who the sender is among the records the member may open, and where it was saved.
 */
public record InboxMessageResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String fromEmail,
        Optional<String> fromName,
        Optional<String> subject,
        @Schema(requiredMode = REQUIRED) String snippet,
        Optional<String> body,
        @Schema(requiredMode = REQUIRED) List<String> attachmentNames,
        @Schema(requiredMode = REQUIRED) Instant receivedAt,
        @Schema(requiredMode = REQUIRED) boolean read,
        Optional<SavedTo> savedTo,
        Optional<Sender> sender) {

    /** Where the message was saved. */
    public record SavedTo(
            @Schema(requiredMode = REQUIRED) UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            @Schema(requiredMode = REQUIRED) Instant savedAt) {}

    /**
     * Who the sender is: known is true when the business knows the address (a customer or a lead has it), also
     * when the member may open none of those records; then the lists are empty.
     */
    public record Sender(
            @Schema(requiredMode = REQUIRED) boolean known,
            Optional<Ref> customer,
            @Schema(requiredMode = REQUIRED) List<Ref> leads,
            @Schema(requiredMode = REQUIRED) List<Ref> projects) {}

    /** A record the member may open. */
    public record Ref(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) boolean closed) {}
}
