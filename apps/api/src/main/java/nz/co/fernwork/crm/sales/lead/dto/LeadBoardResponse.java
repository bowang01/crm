package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadStageResponse;

/**
 * The board: one column per open stage in order, then Won with the leads won since wonSince. Each column
 * has its count and total amount and its first cards, newest first; the next ones come from the lead list
 * with the same filters and the column's stage (and closedFrom = wonSince for Won).
 */
public record LeadBoardResponse(
        @Schema(requiredMode = REQUIRED) Instant wonSince,
        @Schema(requiredMode = REQUIRED) int cardsPerColumn,
        @Schema(requiredMode = REQUIRED) List<LeadBoardColumnResponse> columns) {

    public record LeadBoardColumnResponse(
            @Schema(requiredMode = REQUIRED) LeadStageResponse stage,
            @Schema(requiredMode = REQUIRED) long count,
            @Schema(requiredMode = REQUIRED) BigDecimal totalAmount,
            @Schema(requiredMode = REQUIRED) List<LeadListItemResponse> items) {}
}
