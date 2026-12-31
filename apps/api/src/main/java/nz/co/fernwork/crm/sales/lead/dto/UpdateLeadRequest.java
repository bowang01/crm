package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * The job details of an open lead. The person's details stay as they were given. Without enquiryTypeId the lead
 * has no type (docs/adr/0012-optional-source-and-enquiry-type.md).
 */
public record UpdateLeadRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String name,

        Optional<UUID> enquiryTypeId,
        Optional<@Size(max = 4000) String> description,
        Optional<@Size(max = 500) String> siteAddress,
        Optional<LocalDate> wantedDate,
        Optional<LocalDate> expectedCloseDate,
        @Schema(requiredMode = REQUIRED) int version) {}
