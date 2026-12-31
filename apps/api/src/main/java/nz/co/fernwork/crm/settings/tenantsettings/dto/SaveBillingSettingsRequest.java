package nz.co.fernwork.crm.settings.tenantsettings.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Optional;

/**
 * A prefix is 1 to 8 letters, digits, dashes or slashes. A next number may be lower than one already
 * used: taking a number skips those in use.
 */
public record SaveBillingSettingsRequest(
        @Schema(requiredMode = REQUIRED) @NotNull @Pattern(regexp = PREFIX, message = PREFIX_MESSAGE)
        String quotePrefix,

        @Schema(requiredMode = REQUIRED) @Min(1) @Max(MAX_NUMBER)
        int nextQuoteNumber,

        @Schema(requiredMode = REQUIRED) @Min(1) @Max(365) int quoteValidDays,
        Optional<@Size(max = 5000) String> quoteTerms,

        @Schema(requiredMode = REQUIRED) @NotNull @Pattern(regexp = PREFIX, message = PREFIX_MESSAGE)
        String invoicePrefix,

        @Schema(requiredMode = REQUIRED) @Min(1) @Max(MAX_NUMBER)
        int nextInvoiceNumber,

        @Schema(requiredMode = REQUIRED) @Min(1) @Max(365) int paymentDays,
        Optional<@Size(max = 2000) String> invoiceNote,
        @Schema(requiredMode = REQUIRED) int version) {

    static final String PREFIX = "[A-Za-z0-9/-]{1,8}";
    static final String PREFIX_MESSAGE = "must be 1 to 8 letters, digits, - or /";
    static final long MAX_NUMBER = 999_999_999;
}
