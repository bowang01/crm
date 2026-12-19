package nz.co.fernwork.crm.sales.lead.dto;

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

/** Winning an open lead: the agreed amount excluding GST, and the name and due date of its project. */
public record WinLeadRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String projectName,

        @Schema(requiredMode = REQUIRED) @NotNull @DecimalMin("0") @Digits(integer = 16, fraction = 2)
        BigDecimal amount,

        Optional<LocalDate> dueDate,
        @Schema(requiredMode = REQUIRED) int version) {}
