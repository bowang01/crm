package nz.co.fernwork.crm.tenancy.platform.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;

/**
 * The opened business. setupToken is shown once and not stored: the app builds the set-up link from it. Empty when
 * the admin already has an account with a password and simply signs in.
 */
public record OpenTenantResponse(
        @Schema(requiredMode = REQUIRED) UUID tenantId, Optional<String> setupToken) {}
