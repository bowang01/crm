package nz.co.fernwork.crm.sales.lead;

/**
 * A label worked out from the earlier leads of the same customer, never stored (docs/domain-model.md,
 * "Customers"). Returned: an earlier lead was won and all those projects are completed. Resurrected: no
 * earlier lead was won, but one was lost.
 */
public enum LeadComeback {
    RETURNED,
    RESURRECTED
}
