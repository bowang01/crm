package nz.co.fernwork.crm.settings.leadsource;

import java.util.UUID;

/** A lead source as the list query selects it. intakeKey is null for MANUAL sources. */
record LeadSourceRow(
        UUID id,
        String name,
        LeadSourceKind kind,
        boolean thirdParty,
        boolean active,
        String intakeKey,
        String intakeMailKey,
        AssignMode assignMode,
        UUID assignToUserId,
        UUID defaultEnquiryTypeId,
        int version) {}
