package nz.co.fernwork.crm.tenancy.auth.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The new password with the token of a reset link (docs/adr/0023). */
public record NewPasswordRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 100)
        String token,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String password) {}
