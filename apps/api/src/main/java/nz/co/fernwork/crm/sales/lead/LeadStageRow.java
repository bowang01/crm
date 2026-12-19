package nz.co.fernwork.crm.sales.lead;

import java.util.UUID;

/** A lead stage as the board selects it; outcome is null for an open stage. */
record LeadStageRow(UUID id, String name, String color, String outcome, boolean needsQuote) {}
