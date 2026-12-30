package nz.co.fernwork.crm.messaging.message.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** A file uploaded for an email; send its id in attachmentIds (docs/adr/0018). */
public record MessageAttachmentResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String fileName,
        @Schema(requiredMode = REQUIRED) String contentType,
        @Schema(requiredMode = REQUIRED) long sizeBytes) {}
