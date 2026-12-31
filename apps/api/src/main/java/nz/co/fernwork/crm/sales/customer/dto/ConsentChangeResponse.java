package nz.co.fernwork.crm.sales.customer.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.ConsentOrigin;
import nz.co.fernwork.crm.sales.customer.MarketingChannel;
import nz.co.fernwork.crm.sales.customer.MarketingConsent;

/** One change of a customer's marketing consent; byName is absent when nobody was signed in. */
public record ConsentChangeResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) MarketingChannel channel,
        @Schema(requiredMode = REQUIRED) MarketingConsent consent,
        @Schema(requiredMode = REQUIRED) ConsentOrigin origin,
        Optional<String> byName,
        @Schema(requiredMode = REQUIRED) Instant changedAt) {}
