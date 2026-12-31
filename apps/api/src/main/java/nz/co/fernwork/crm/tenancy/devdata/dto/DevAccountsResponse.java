package nz.co.fernwork.crm.tenancy.devdata.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Optional;

/**
 * The accounts of the local development businesses and the password they share, for quick sign-in on the
 * sign-in page. Empty, without a password, unless CRM_DEV_SEED_PASSWORD is set, which only a local
 * development environment does.
 */
public record DevAccountsResponse(
        Optional<String> password,
        @Schema(requiredMode = REQUIRED) List<DevAccountResponse> accounts) {

    /** One member of one business. */
    public record DevAccountResponse(
            @Schema(requiredMode = REQUIRED) String email,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) String business,
            @Schema(requiredMode = REQUIRED) String role,
            Optional<String> team,
            @Schema(requiredMode = REQUIRED) boolean active) {}
}
