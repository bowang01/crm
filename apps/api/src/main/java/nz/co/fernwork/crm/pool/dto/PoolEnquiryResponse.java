package nz.co.fernwork.crm.pool.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.pool.PoolEnquiryStatus;
import nz.co.fernwork.crm.pool.PoolPrivacyNotice;

/**
 * An enquiry in the pool, as it was sent. receivedAt is when it arrived. conversationId is the shared-inbox
 * conversation of platform mail.
 */
public record PoolEnquiryResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) PoolRefResponse source,
        Optional<String> sourceDetail,
        Optional<PoolRefResponse> enquiryType,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<String> companyName,
        Optional<String> phone,
        Optional<String> email,
        Optional<String> message,
        @Schema(requiredMode = REQUIRED) PoolPrivacyNotice privacyNoticeStatus,
        @Schema(requiredMode = REQUIRED) PoolEnquiryStatus status,
        @Schema(requiredMode = REQUIRED) Instant receivedAt,
        @Schema(requiredMode = REQUIRED) int version,
        @Schema(requiredMode = REQUIRED) boolean consentEmail,
        @Schema(requiredMode = REQUIRED) boolean consentSms,
        Optional<UUID> conversationId) {

    /** A source or enquiry type by id and name. */
    public record PoolRefResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
