package nz.co.fernwork.crm.campaigns.segment.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateSegmentRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull @Valid SegmentRuleRequest rule) {}
