package nz.co.fernwork.crm.activities.attachment.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * A file or photo on a record. hasThumbnail is true for photos (JPG, PNG, GIF) and for PDFs whose first page could
 * be drawn; the thumbnail is at /api/v1/attachments/{id}/thumbnail. canDelete is true for whoever may delete it,
 * and may replace an edited photo.
 */
public record AttachmentResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String fileName,
        @Schema(requiredMode = REQUIRED) String contentType,
        @Schema(requiredMode = REQUIRED) long sizeBytes,
        @Schema(requiredMode = REQUIRED) boolean hasThumbnail,
        @Schema(requiredMode = REQUIRED) UUID customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,
        Optional<UploaderResponse> uploadedBy,
        @Schema(requiredMode = REQUIRED) boolean canDelete,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        @Schema(requiredMode = REQUIRED) int version) {

    /** Who uploaded the file. */
    public record UploaderResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
