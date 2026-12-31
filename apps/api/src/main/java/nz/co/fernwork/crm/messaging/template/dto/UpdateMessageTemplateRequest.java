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

        @Schema(description = "The text of an SMS template") Optional<@Size(max = 1000) String> body,

        @Schema(description = "The HTML of an email template; cleaned by the server (docs/adr/0018)")
        Optional<@Size(max = 100_000) String> bodyHtml,

        @Schema(requiredMode = REQUIRED) int version) {}
