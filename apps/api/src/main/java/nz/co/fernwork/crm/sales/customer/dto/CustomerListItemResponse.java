package nz.co.fernwork.crm.sales.customer.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.PrivacyNoticeStatus;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse.CustomerRefResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse.CustomerSourceResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse.CustomerStageResponse;

/** One row of the customer list. */
public record CustomerListItemResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<String> companyName,
        Optional<String> jobTitle,
        Optional<String> phone,
        Optional<String> email,
        @Schema(requiredMode = REQUIRED) boolean enquiryOnly,
        Optional<CustomerStageResponse> stage,
        @Schema(requiredMode = REQUIRED) CustomerSourceResponse source,
        @Schema(requiredMode = REQUIRED) PrivacyNoticeStatus privacyNoticeStatus,
        Optional<CustomerRefResponse> owner,
        @Schema(requiredMode = REQUIRED) Instant createdAt) {}
