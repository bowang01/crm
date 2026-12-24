package nz.co.fernwork.crm.messaging.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;

/**
 * An email to one person, from exactly one of a customer, a lead and a project. A quote of that customer
 * can be attached as a PDF, and from a project an issued invoice made in the CRM. With conversationId it is a reply in that conversation: the conversation must be
 * linked to this record and the address must be the conversation's; without, it starts a new conversation.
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

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 5000)
        String body,

        Optional<UUID> quoteId,
        Optional<UUID> conversationId,
        Optional<UUID> invoiceId) {}
