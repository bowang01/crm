package nz.co.fernwork.crm.messaging.template.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Optional;

/** The channel of a template cannot change. */
public record UpdateMessageTemplateRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 100)
        String name,

        Optional<@Size(max = 300) String> subject,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 5000)
        String body,

        @Schema(requiredMode = REQUIRED) int version) {}
