package nz.co.fernwork.crm.settings.quotepackage;

import java.util.UUID;

/** A standard quote as the list query selects it. */
record QuotePackageRow(UUID id, String name, int version) {}
