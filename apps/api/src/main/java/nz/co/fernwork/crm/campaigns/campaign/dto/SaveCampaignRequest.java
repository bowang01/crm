package nz.co.fernwork.crm.campaigns.campaign.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.campaign.CampaignRepeat;

public record SaveCampaignRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull UUID segmentId,
        @Size(max = 300) String subject,
        @Size(max = 5000) String body,
        @NotNull CampaignRepeat repeatEvery,
        Instant firstSendAt,
        Boolean schedule,
        @PositiveOrZero Integer version) {}
