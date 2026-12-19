package nz.co.fernwork.crm.sales.project;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** The details of a project that the member writes: the job, the agreed amount excluding GST and the dates. */
record ProjectJob(
        String name,
        Optional<UUID> enquiryTypeId,
        Optional<String> description,
        Optional<String> siteAddress,
        Optional<BigDecimal> amount,
        Optional<LocalDate> startDate,
        Optional<LocalDate> dueDate) {}
