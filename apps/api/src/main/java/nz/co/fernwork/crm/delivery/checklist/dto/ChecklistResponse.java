package nz.co.fernwork.crm.delivery.checklist.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The checklist of a project. A project that has none yet shows the business's default items with version 0 and
 * saved false; the first save makes it. mayReopen tells whether the member may take a sign-off back.
 */
public record ChecklistResponse(
        @Schema(requiredMode = REQUIRED) List<ChecklistItemResponse> items,
        Optional<SignOffResponse> signOff,
        @Schema(requiredMode = REQUIRED) boolean saved,
        @Schema(requiredMode = REQUIRED) boolean mayReopen,
        @Schema(requiredMode = REQUIRED) int version) {

    public record ChecklistItemResponse(
            @Schema(requiredMode = REQUIRED) String text,
            @Schema(requiredMode = REQUIRED) boolean done) {}

    /** signatureFileId is the attachment with the drawn signature (download it like any file of the project). */
    public record SignOffResponse(
            @Schema(requiredMode = REQUIRED) String signerName,
            @Schema(requiredMode = REQUIRED) Instant signedAt,
            @Schema(requiredMode = REQUIRED) UUID signatureFileId) {}
}
