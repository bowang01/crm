package nz.co.fernwork.crm.settings.quotepackage;

import java.math.BigDecimal;
import java.util.UUID;

/** A line of a standard quote with its service, as the list query selects it; unit may be null. */
record QuotePackageLineRow(
        UUID packageId,
        UUID serviceId,
        String serviceName,
        String unit,
        BigDecimal unitPrice,
        boolean serviceActive,
        BigDecimal quantity) {}
