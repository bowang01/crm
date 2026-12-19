package nz.co.fernwork.crm.imports.importjob.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.imports.importjob.ImportEntityType;
import nz.co.fernwork.crm.imports.importjob.ImportJobStatus;

/** An import and its result. The errors name the row (the line of the file, header = 1), field and code. */
public record ImportJobResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) ImportEntityType entityType,
        @Schema(requiredMode = REQUIRED) ImportJobStatus status,
        @Schema(requiredMode = REQUIRED) String fileName,
        @Schema(requiredMode = REQUIRED) int totalRows,
        @Schema(requiredMode = REQUIRED) int importedRows,
        @Schema(requiredMode = REQUIRED) int failedRows,
        @Schema(requiredMode = REQUIRED) List<ImportErrorResponse> errors,
        Optional<Instant> completedAt) {

    /** field is empty when the whole row is the problem, e.g. a known email is reported on "email". */
    public record ImportErrorResponse(
            @Schema(requiredMode = REQUIRED) int row,
            @Schema(requiredMode = REQUIRED) String field,
            @Schema(requiredMode = REQUIRED) String code) {}
}
