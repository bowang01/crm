package nz.co.fernwork.crm.inbox.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.inbox.message.ThreadDirection;

/**
 * A conversation as a thread (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md): received and sent
 * mail, oldest first, the newest 200 at most. Without mayRead the messages are left out (linked to a record the
 * member cannot open); mayReply needs a linked conversation the member may read. inPool: an open pool enquiry came
 * from it, so it is taken from the pool, not linked or deleted here.
 */
public record ConversationResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String outsideEmail,
        Optional<String> outsideName,
        Optional<String> subject,
        Optional<LinkedTo> linkedTo,
        @Schema(requiredMode = REQUIRED) boolean inPool,
        @Schema(requiredMode = REQUIRED) boolean mayRead,
        @Schema(requiredMode = REQUIRED) boolean mayReply,
        @Schema(requiredMode = REQUIRED) Sender sender,
        @Schema(requiredMode = REQUIRED) List<ThreadMessage> messages,
        @Schema(requiredMode = REQUIRED) long messageTotal) {

    /** The record the conversation is linked to: replies are sent from it, received mail is filed on it. */
    public record LinkedTo(
            @Schema(requiredMode = REQUIRED) UUID customerId, Optional<UUID> leadId, Optional<UUID> projectId) {}

    /**
     * Who the outside address is: known is true when the business knows it (a customer or a lead has it), also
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

    /**
     * One message of the thread. RECEIVED mail has read and the attachment names; SENT mail has its delivery state,
     * an error code when it failed, and the member who sent it.
     */
    public record ThreadMessage(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) ThreadDirection direction,
            @Schema(requiredMode = REQUIRED) Instant at,
            Optional<String> subject,
            @Schema(requiredMode = REQUIRED) String body,
            @Schema(requiredMode = REQUIRED) List<String> attachmentNames,
            @Schema(requiredMode = REQUIRED) boolean read,

            @Schema(
                    description = "Delivery state of sent mail",
                    allowableValues = {"QUEUED", "SENT", "DELIVERED", "FAILED", "BOUNCED"})
            Optional<String> status,

            Optional<String> errorCode,
            Optional<String> senderName) {}
}
