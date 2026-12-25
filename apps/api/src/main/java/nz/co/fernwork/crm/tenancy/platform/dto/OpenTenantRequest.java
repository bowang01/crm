package nz.co.fernwork.crm.tenancy.platform.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import nz.co.fernwork.crm.tenancy.tenant.TenantStatus;

/** Opens a business with its first admin (docs/adr/0017). The time zone defaults to Pacific/Auckland. */
public record OpenTenantRequest(
        @NotBlank @Size(max = 200) String name,
        Optional<@Size(max = 60) String> timeZone,

        @Schema(description = "TRIAL or ACTIVE; a business is not opened suspended") @NotNull
        TenantStatus status,

        @NotBlank @Size(max = 200) String adminName,
        @NotBlank @Email @Size(max = 256) String adminEmail) {}
