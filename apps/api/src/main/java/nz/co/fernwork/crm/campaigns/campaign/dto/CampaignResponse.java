package nz.co.fernwork.crm.campaigns.campaign.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.campaign.CampaignRepeat;
import nz.co.fernwork.crm.campaigns.campaign.CampaignStatus;

public record CampaignResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        @Schema(requiredMode = REQUIRED) UUID segmentId,
        @Schema(requiredMode = REQUIRED) UUID ownerId,
        Optional<String> subject,
        Optional<String> body,
        @Schema(requiredMode = REQUIRED) CampaignStatus status,
        @Schema(requiredMode = REQUIRED) CampaignRepeat repeatEvery,
        Optional<Instant> firstSendAt,
        Optional<Instant> nextSendAt,
        @Schema(requiredMode = REQUIRED) int version) {}
