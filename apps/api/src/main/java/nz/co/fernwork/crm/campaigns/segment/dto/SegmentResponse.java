package nz.co.fernwork.crm.campaigns.segment.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

public record SegmentResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        @Schema(requiredMode = REQUIRED) SegmentRuleResponse rule,
        @Schema(requiredMode = REQUIRED) AudienceResponse audience,
        @Schema(requiredMode = REQUIRED) int version) {}
