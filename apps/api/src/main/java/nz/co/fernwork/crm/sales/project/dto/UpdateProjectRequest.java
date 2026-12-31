package nz.co.fernwork.crm.sales.project.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** The details of a project. Whatever is left out is cleared; the customer and the status do not change here. */
public record UpdateProjectRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String name,

        Optional<UUID> enquiryTypeId,
        Optional<@Size(max = 4000) String> description,
        Optional<@Size(max = 500) String> siteAddress,
        Optional<@DecimalMin("0") @Digits(integer = 16, fraction = 2) BigDecimal> amount,
        Optional<LocalDate> startDate,
        Optional<LocalDate> dueDate,
        @Schema(requiredMode = REQUIRED) int version) {}
