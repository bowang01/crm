package nz.co.fernwork.crm.invoicing.connection.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** The Xero account that invoice lines are booked to, e.g. 200 (Sales). */
public record UpdateXeroSettingsRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9._-]{1,10}") String salesAccountCode, int version) {}
