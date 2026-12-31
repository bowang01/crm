package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.sales.lead.FollowUpReason;

/**
 * The lead figures of the home page, over the leads the member may open. Amounts exclude GST. Open quotes
 * are the open leads that have a quote; win rate is won against lost (disqualified leads never counted).
 * Follow-ups are open leads whose close date has passed, then those still at the first stage, the longest
 * wait first; only the first few come with the total.
 */
public record LeadSummaryResponse(
        @Schema(requiredMode = REQUIRED) BigDecimal openQuotesAmount,
        @Schema(requiredMode = REQUIRED) long openQuotesCount,
        @Schema(requiredMode = REQUIRED) BigDecimal wonThisMonthAmount,
        @Schema(requiredMode = REQUIRED) long wonThisMonthCount,
        @Schema(requiredMode = REQUIRED) long wonCount,
        @Schema(requiredMode = REQUIRED) long lostCount,
        @Schema(requiredMode = REQUIRED) List<LeadSummaryStageResponse> stages,
        @Schema(requiredMode = REQUIRED) long followUpCount,
        @Schema(requiredMode = REQUIRED) List<LeadFollowUpResponse> followUps) {

    /** An open stage with its open leads and their quoted amount. */
    public record LeadSummaryStageResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) String color,
            @Schema(requiredMode = REQUIRED) long count,
            @Schema(requiredMode = REQUIRED) BigDecimal amount) {}

    public record LeadFollowUpResponse(
            @Schema(requiredMode = REQUIRED) LeadListItemResponse lead,
            @Schema(requiredMode = REQUIRED) FollowUpReason reason) {}
}
