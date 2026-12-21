package nz.co.fernwork.crm.campaigns.campaign.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record UnsubscribePageResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String business) {}
