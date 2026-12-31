package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadRefResponse;

/**
 * One stage change. fromStage is absent on creation; a stage that was deleted later has no name and is
 * absent too.
 */
public record LeadStageHistoryResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        Optional<LeadRefResponse> fromStage,
        Optional<LeadRefResponse> toStage,
        @Schema(requiredMode = REQUIRED) boolean creation,
        Optional<BigDecimal> amount,
        Optional<String> reason,
        @Schema(requiredMode = REQUIRED) boolean correction,
        @Schema(requiredMode = REQUIRED) Instant changedAt,
        Optional<LeadRefResponse> changedBy) {}
