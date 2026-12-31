package nz.co.fernwork.crm.settings.tenantsettings.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;

/**
 * The company profile shown on quotes and invoices. name is the business name of the tenant; the time
 * zone and currency are shown, not changed here. version is the version of the settings row.
 */
public record CompanyProfileResponse(
        @Schema(requiredMode = REQUIRED) String name,
        Optional<String> legalName,
        Optional<String> nzbn,
        @Schema(requiredMode = REQUIRED) boolean gstRegistered,
        Optional<String> gstNumber,
        Optional<String> address,
        Optional<String> phone,
        Optional<String> email,
        Optional<String> website,
        Optional<String> bankAccount,
        @Schema(requiredMode = REQUIRED) String timeZone,
        @Schema(requiredMode = REQUIRED) String currency,
        @Schema(requiredMode = REQUIRED) int version) {}
