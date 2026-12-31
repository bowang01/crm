package nz.co.fernwork.crm.campaigns.segment.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.segment.SegmentPeriod;
import nz.co.fernwork.crm.campaigns.segment.SegmentWho;

public record SegmentRuleResponse(
        @Schema(requiredMode = REQUIRED) SegmentWho who,
        Optional<UUID> stageId,
        Optional<SegmentPeriod> completed,
        Optional<SegmentPeriod> since,
        Optional<UUID> sourceId,
        Optional<UUID> enquiryTypeId,
        Optional<String> city) {}
