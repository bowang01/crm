package nz.co.fernwork.crm.sales.customer;

import java.time.Instant;
import java.util.UUID;

/** A customer with the names of its linked rows, as the queries select it. Missing links are null. */
record CustomerRow(
        UUID id,
        String name,
        String companyName,
        String jobTitle,
        String phone,
        String email,
        String addressLine1,
        String addressLine2,
        String suburb,
        String city,
        String postcode,
        String countryCode,
        UUID stageId,
        String stageName,
        String stageColor,
        UUID enquiryTypeId,
        String enquiryTypeName,
        UUID sourceId,
        String sourceName,
        // Null with the source: a customer may have none
        Boolean sourceThirdParty,
        String sourceDetail,
        PrivacyNoticeStatus privacyNoticeStatus,
        Instant privacyNotifiedAt,
        MarketingConsent emailConsent,
        MarketingConsent smsConsent,
        String remark,
        UUID ownerId,
        String ownerName,
        UUID teamId,
        String teamName,
        Instant createdAt,
        Instant updatedAt,
        int version) {}
