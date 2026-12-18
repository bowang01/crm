package nz.co.fernwork.crm.settings.serviceitem;

import java.math.BigDecimal;
import java.util.UUID;

/** A service as the list query selects it; unit is null when the service has none. */
record ServiceItemRow(UUID id, String name, String unit, BigDecimal unitPrice, boolean active, int version) {}
