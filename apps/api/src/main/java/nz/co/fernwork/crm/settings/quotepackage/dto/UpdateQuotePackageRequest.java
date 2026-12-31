package nz.co.fernwork.crm.settings.quotepackage.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Replaces the name and all lines. A line may keep a hidden service the standard quote already had; any
 * other line needs a shown one.
 */
public record UpdateQuotePackageRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 80)
        String name,

        @Schema(requiredMode = REQUIRED) @NotNull @Size(min = 1, max = 50)
        List<@Valid @NotNull QuotePackageLineRequest> lines,

        @Schema(requiredMode = REQUIRED) int version) {}
