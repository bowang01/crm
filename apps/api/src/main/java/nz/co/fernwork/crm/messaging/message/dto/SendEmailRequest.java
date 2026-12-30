package nz.co.fernwork.crm.messaging.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * An email to one person, from exactly one of a customer, a lead and a project. A quote of that customer
 * can be attached as a PDF, and from a project an issued invoice made in the CRM. With conversationId it is a reply in that conversation: the conversation must be
 * linked to this record and the address must be the conversation's; without, it starts a new conversation.
 * The text is bodyHtml from the editor (cleaned on the server, its plain text at most 10,000 characters) or plain
 * body; exactly one of them. attachmentIds are the sender's own uploads (at most 10 files, 10 MB together).
 */
public record SendEmailRequest(
        Optional<UUID> customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,

        @Schema(requiredMode = REQUIRED)
        @NotBlank
        @Size(max = 254)
        @Pattern(regexp = "^[^\\s@,;<>]+@[^\\s@,;<>]+\\.[^\\s@,;<>]+$", message = "not an email address")
        String to,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 300) @Pattern(regexp = "^[^\\r\\n]*$")
        String subject,

        @Schema(description = "Plain text; give this or bodyHtml")
        Optional<@Size(max = 5000) String> body,

        @Schema(description = "HTML from the editor; give this or body")
        Optional<@Size(max = 100_000) String> bodyHtml,

        // The constraint goes on the type argument: Hibernate Validator has no @Size for Optional itself
        Optional<@Size(max = 10) List<UUID>> attachmentIds,

        Optional<UUID> quoteId,
        Optional<UUID> conversationId,
        Optional<UUID> invoiceId) {}
