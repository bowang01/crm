package nz.co.fernwork.crm.sales.project.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * A project on its own, at the first status. It belongs to the owner of the customer; only for an Enquiry
 * only customer, which has no owner, ownerId says who becomes the first owner of the customer and the project.
 */
public record CreateProjectRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID customerId,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String name,

        Optional<UUID> enquiryTypeId,
        Optional<@Size(max = 4000) String> description,
        Optional<@Size(max = 500) String> siteAddress,
        Optional<@DecimalMin("0") @Digits(integer = 16, fraction = 2) BigDecimal> amount,
        Optional<LocalDate> startDate,
        Optional<LocalDate> dueDate,
        Optional<UUID> ownerId) {}
