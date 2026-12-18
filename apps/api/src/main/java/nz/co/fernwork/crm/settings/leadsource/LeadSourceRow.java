package nz.co.fernwork.crm.settings.leadsource;

import java.util.UUID;

/** A lead source as the list query selects it. */
record LeadSourceRow(UUID id, String name, LeadSourceKind kind, boolean thirdParty, boolean active, int version) {}
