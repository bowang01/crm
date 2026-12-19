package nz.co.fernwork.crm.sales.lead;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** The job a lead is about; it moves on to the project when the lead is won. Values are already cleaned. */
record LeadJob(
        String name,
        Optional<UUID> enquiryTypeId,
        Optional<String> description,
        Optional<String> siteAddress,
        Optional<LocalDate> wantedDate,
        Optional<LocalDate> expectedCloseDate) {}
