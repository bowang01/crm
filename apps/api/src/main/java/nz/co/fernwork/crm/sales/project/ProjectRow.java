package nz.co.fernwork.crm.sales.project;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A project with the names of its linked rows, as the queries select it. Missing links are null. */
record ProjectRow(
        UUID id,
        String name,
        UUID customerId,
        UUID leadId,
        UUID stageId,
        String stageName,
        String stageColor,
        boolean completed,
        UUID enquiryTypeId,
        String enquiryTypeName,
        String description,
        String siteAddress,
        BigDecimal amount,
        LocalDate startDate,
        LocalDate dueDate,
        Instant completedAt,
        UUID ownerId,
        String ownerName,
        UUID teamId,
        String teamName,
        Instant createdAt,
        Instant updatedAt,
        int version) {}
