package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.PrivacyNoticeStatus;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadRefResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadStageResponse;

/** One row of the lead list or one card of the board; version lets the board move it. */
public record LeadListItemResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        @Schema(requiredMode = REQUIRED) String personName,
        Optional<String> companyName,
        Optional<String> phone,
        Optional<String> email,
        @Schema(requiredMode = REQUIRED) LeadStageResponse stage,
        Optional<LeadRefResponse> enquiryType,
        @Schema(requiredMode = REQUIRED) LeadRefResponse source,
        Optional<BigDecimal> amount,
        @Schema(requiredMode = REQUIRED) boolean hasQuote,
        Optional<LocalDate> expectedCloseDate,
        Optional<LeadRefResponse> owner,
        @Schema(requiredMode = REQUIRED) PrivacyNoticeStatus privacyNoticeStatus,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        Optional<Instant> closedAt,
        @Schema(requiredMode = REQUIRED) int version) {}
