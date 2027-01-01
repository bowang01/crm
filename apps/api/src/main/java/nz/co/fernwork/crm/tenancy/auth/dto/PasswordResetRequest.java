package nz.co.fernwork.crm.tenancy.auth.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The email of the account whose password was forgotten (docs/adr/0023). */
public record PasswordResetRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Email @Size(max = 256)
        String email) {}
