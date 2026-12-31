package nz.co.fernwork.crm.campaigns.segment.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Who a rule picks among the customers the member may open: how many match, how many can be sent marketing
 * email, and how many are left out as unsubscribed, never asked, or subscribed without an email address.
 */
public record AudienceResponse(
        @Schema(requiredMode = REQUIRED) long matched,
        @Schema(requiredMode = REQUIRED) long receiving,
        @Schema(requiredMode = REQUIRED) long unsubscribed,
        @Schema(requiredMode = REQUIRED) long notAsked,
        @Schema(requiredMode = REQUIRED) long noAddress) {}
