package nz.co.fernwork.crm.sales.customer.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.MarketingConsent;
import nz.co.fernwork.crm.sales.customer.PrivacyNoticeStatus;

/** One customer with everything the detail page shows. Without an owner it is Enquiry only and has no stage. */
public record CustomerResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<String> companyName,
        Optional<String> jobTitle,
        Optional<String> phone,
        Optional<String> email,
        Optional<String> addressLine1,
        Optional<String> addressLine2,
        Optional<String> suburb,
        Optional<String> city,
        Optional<String> postcode,
        @Schema(requiredMode = REQUIRED) String countryCode,
        @Schema(requiredMode = REQUIRED) boolean enquiryOnly,
        Optional<CustomerStageResponse> stage,
        Optional<CustomerRefResponse> enquiryType,
        @Schema(requiredMode = REQUIRED) CustomerSourceResponse source,
        Optional<String> sourceDetail,
        @Schema(requiredMode = REQUIRED) PrivacyNoticeStatus privacyNoticeStatus,
        Optional<Instant> privacyNotifiedAt,
        Optional<MarketingConsent> emailConsent,
        Optional<MarketingConsent> smsConsent,
        Optional<String> remark,
        Optional<CustomerRefResponse> owner,
        Optional<CustomerRefResponse> team,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        @Schema(requiredMode = REQUIRED) Instant updatedAt,
        @Schema(requiredMode = REQUIRED) int version) {

    /** A customer status with its colour. */
    public record CustomerStageResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) String color) {}

    /** The id and name of a linked row: owner, team or enquiry type. */
    public record CustomerRefResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}

    /** Where the customer came from; a third-party source needs a privacy notice. */
    public record CustomerSourceResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) boolean thirdParty) {}
}
