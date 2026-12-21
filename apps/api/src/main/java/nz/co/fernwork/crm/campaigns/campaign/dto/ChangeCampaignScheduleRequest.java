package nz.co.fernwork.crm.campaigns.campaign.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record ChangeCampaignScheduleRequest(
        @NotNull @PositiveOrZero Integer version, @NotNull Boolean pause) {}
