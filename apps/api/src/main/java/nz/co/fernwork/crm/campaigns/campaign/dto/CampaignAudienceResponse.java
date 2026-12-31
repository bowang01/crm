package nz.co.fernwork.crm.campaigns.campaign.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import nz.co.fernwork.crm.campaigns.segment.dto.AudienceResponse;

public record CampaignAudienceResponse(
        @Schema(requiredMode = REQUIRED) AudienceResponse audience,
        @Schema(requiredMode = REQUIRED) long previouslyReached) {}
