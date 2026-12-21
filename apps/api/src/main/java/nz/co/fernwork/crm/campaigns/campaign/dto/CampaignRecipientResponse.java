package nz.co.fernwork.crm.campaigns.campaign.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.campaign.CampaignRecipientStatus;

public record CampaignRecipientResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) Instant sendAt,
        Optional<String> address,
        @Schema(requiredMode = REQUIRED) CampaignRecipientStatus status,
        Optional<String> errorCode,
        Optional<Instant> sentAt) {}
