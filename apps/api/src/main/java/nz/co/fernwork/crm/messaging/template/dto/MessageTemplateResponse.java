package nz.co.fernwork.crm.messaging.template.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.template.MessageChannel;

/** A template as saved, with its words in braces not yet filled. */
public record MessageTemplateResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) MessageChannel channel,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<String> subject,

        @Schema(requiredMode = REQUIRED, description = "Plain text; for an email template derived from the HTML")
        String body,

        Optional<String> bodyHtml,
        @Schema(requiredMode = REQUIRED) int version) {}
