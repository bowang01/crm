package nz.co.fernwork.crm.sales.project.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse.ProjectStageResponse;

/**
 * The board: one column per status in order. Completed shows the projects completed since completedSince.
 * Each column has its count and total amount and its first cards, newest first; the next ones come from the
 * project list with the same filters and the column's status (and completedFrom = completedSince for Completed).
 */
public record ProjectBoardResponse(
        @Schema(requiredMode = REQUIRED) Instant completedSince,
        @Schema(requiredMode = REQUIRED) int cardsPerColumn,
        @Schema(requiredMode = REQUIRED) List<ProjectBoardColumnResponse> columns) {

    public record ProjectBoardColumnResponse(
            @Schema(requiredMode = REQUIRED) ProjectStageResponse stage,
            @Schema(requiredMode = REQUIRED) long count,
            @Schema(requiredMode = REQUIRED) BigDecimal totalAmount,
            @Schema(requiredMode = REQUIRED) List<ProjectListItemResponse> items) {}
}
