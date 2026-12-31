package nz.co.fernwork.crm.campaigns.segment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.segment.SegmentPeriod;
import nz.co.fernwork.crm.campaigns.segment.SegmentWho;

/** The conditions of a segment. stageId (customer status) and completed are for CUSTOMERS only. */
public record SegmentRuleRequest(
        @NotNull SegmentWho who,
        Optional<UUID> stageId,
        Optional<SegmentPeriod> completed,
        Optional<SegmentPeriod> since,
        Optional<UUID> sourceId,
        Optional<UUID> enquiryTypeId,
        Optional<@Size(max = 100) String> city) {}
