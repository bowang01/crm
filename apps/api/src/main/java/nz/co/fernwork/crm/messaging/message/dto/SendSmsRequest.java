package nz.co.fernwork.crm.messaging.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;

/** An SMS to one number, from exactly one of a customer, a lead and a project. */
public record SendSmsRequest(
        Optional<UUID> customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 30)
        String to,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 1000)
        String body) {}
