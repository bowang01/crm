package nz.co.fernwork.crm.sales.project;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * What a won lead hands on to its project: the job, the agreed amount excluding GST and the lead's owner
 * with their current team.
 */
public record WonLead(
        UUID leadId,
        UUID customerId,
        String name,
        Optional<UUID> enquiryTypeId,
        Optional<String> description,
        Optional<String> siteAddress,
        BigDecimal amount,
        Optional<LocalDate> dueDate,
        UUID ownerId,
        Optional<UUID> ownerTeamId) {}
