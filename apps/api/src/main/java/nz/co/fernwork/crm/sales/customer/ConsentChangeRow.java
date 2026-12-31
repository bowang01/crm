package nz.co.fernwork.crm.sales.customer;

import java.time.Instant;
import java.util.UUID;

/** A consent change as the query selects it; byName is null when nobody was signed in. */
record ConsentChangeRow(
        UUID id,
        MarketingChannel channel,
        MarketingConsent consent,
        ConsentOrigin origin,
        String byName,
        Instant changedAt) {}
