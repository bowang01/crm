package nz.co.fernwork.crm.pool;

import java.time.Instant;
import java.util.UUID;

/** A pool enquiry as the queries select it, with the names of its source and enquiry type. */
record PoolEnquiryRow(
        UUID id,
        UUID sourceId,
        String sourceName,
        String sourceDetail,
        UUID enquiryTypeId,
        String enquiryTypeName,
        String name,
        String companyName,
        String phone,
        String email,
        String message,
        PoolPrivacyNotice privacyNoticeStatus,
        PoolEnquiryStatus status,
        Instant createdAt,
        int version,
        boolean consentEmail,
        boolean consentSms,
        UUID conversationId) {}
