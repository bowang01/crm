package nz.co.fernwork.crm.sales.lead;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.PrivacyNoticeStatus;

/** A lead with the names of its linked rows, as the queries select it. Missing links are null. */
record LeadRow(
        UUID id,
        String name,
        UUID customerId,
        String personName,
        String companyName,
        String jobTitle,
        String phone,
        String email,
        UUID stageId,
        String stageName,
        String stageColor,
        String stageOutcome,
        boolean stageNeedsQuote,
        UUID enquiryTypeId,
        String enquiryTypeName,
        String description,
        String siteAddress,
        LocalDate wantedDate,
        BigDecimal amount,
        LocalDate expectedCloseDate,
        Instant closedAt,
        String closedReason,
        UUID sourceId,
        String sourceName,
        // Null with the source: a lead may have none
        Boolean sourceThirdParty,
        String sourceDetail,
        PrivacyNoticeStatus privacyNoticeStatus,
        Instant privacyNotifiedAt,
        UUID ownerId,
        String ownerName,
        UUID teamId,
        String teamName,
        Instant createdAt,
        Instant updatedAt,
        int version) {}
