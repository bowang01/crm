package nz.co.fernwork.crm.sales.customer.dto;

import jakarta.validation.constraints.NotNull;
import nz.co.fernwork.crm.sales.customer.MarketingChannel;
import nz.co.fernwork.crm.sales.customer.MarketingConsent;

/** What the person told the member about marketing on one channel. */
public record RecordConsentRequest(
        @NotNull MarketingChannel channel, @NotNull MarketingConsent consent) {}
