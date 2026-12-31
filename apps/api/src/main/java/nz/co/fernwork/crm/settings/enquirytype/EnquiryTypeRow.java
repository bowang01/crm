package nz.co.fernwork.crm.settings.enquirytype;

import java.util.UUID;

/** An enquiry type as the list query selects it. */
record EnquiryTypeRow(UUID id, String name, boolean active, int version) {}
