package nz.co.fernwork.crm.messaging.template.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;

/** A template filled in for one record, for the member to read and change before sending. */
public record FilledTemplateResponse(
        Optional<String> subject,
        @Schema(requiredMode = REQUIRED) String body,

        @Schema(description = "For an email template: the filled HTML for the editor")
        Optional<String> bodyHtml) {}
