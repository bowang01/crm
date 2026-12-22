package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.PrivacyNoticeStatus;
import nz.co.fernwork.crm.sales.lead.LeadComeback;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LeadOutcome;

/**
 * One lead. hasQuote decides the stages that need a quote and Lost; the amount comes from the quote,
 * excluding GST. comeback is the Returned or Resurrected label the tenant shows. project is the project
 * of a won lead, when the member may open it. The customer is absent
 * when it was deleted; its name is shown also when the member may not open it. The enquiry type and the source
 * are absent when not recorded.
 */
public record LeadResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<LeadCustomerResponse> customer,
        @Schema(requiredMode = REQUIRED) String personName,
        Optional<String> companyName,
        Optional<String> jobTitle,
        Optional<String> phone,
        Optional<String> email,
        @Schema(requiredMode = REQUIRED) LeadStageResponse stage,
        Optional<LeadRefResponse> enquiryType,
        Optional<String> description,
        Optional<String> siteAddress,
        Optional<LocalDate> wantedDate,
        Optional<BigDecimal> amount,
        @Schema(requiredMode = REQUIRED) boolean hasQuote,
        Optional<LocalDate> expectedCloseDate,
        Optional<Instant> closedAt,
        Optional<String> closedReason,
        Optional<LeadSourceLinkResponse> source,
        Optional<String> sourceDetail,
        @Schema(requiredMode = REQUIRED) PrivacyNoticeStatus privacyNoticeStatus,
        Optional<Instant> privacyNotifiedAt,
        Optional<LeadRefResponse> owner,
        Optional<LeadRefResponse> team,
        Optional<LeadRefResponse> project,
        Optional<LeadComeback> comeback,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        @Schema(requiredMode = REQUIRED) Instant updatedAt,
        @Schema(requiredMode = REQUIRED) int version) {

    /** A lead stage; open stages have no outcome. */
    public record LeadStageResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) String color,
            Optional<LeadOutcome> outcome,
            @Schema(requiredMode = REQUIRED) boolean needsQuote) {}

    public record LeadRefResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}

    public record LeadSourceLinkResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) boolean thirdParty) {}

    public record LeadCustomerResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) boolean mayOpen) {}
}
