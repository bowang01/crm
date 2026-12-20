package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * A new lead, for a customer the member can open (customerId) or for a person (exactly one of the two). A
 * person with the email or phone of a known customer becomes a lead of that customer. The owner must be
 * within the role's "create for" reach. The source and its detail cannot change later. With poolEnquiryId
 * the lead takes that open pool enquiry (the member needs the switch "use the pool", and the source must be
 * the enquiry's), or fails with CONFLICT when a colleague was first.
 */
public record CreateLeadRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String name,

        @Schema(requiredMode = REQUIRED) @NotNull UUID enquiryTypeId,
        Optional<@Size(max = 4000) String> description,
        Optional<@Size(max = 500) String> siteAddress,
        Optional<LocalDate> wantedDate,
        Optional<LocalDate> expectedCloseDate,
        Optional<UUID> customerId,
        Optional<@Valid LeadPersonRequest> person,
        @Schema(requiredMode = REQUIRED) @NotNull UUID sourceId,
        Optional<@Size(max = 300) String> sourceDetail,
        @Schema(requiredMode = REQUIRED) @NotNull UUID ownerId,
        Optional<UUID> poolEnquiryId) {}
