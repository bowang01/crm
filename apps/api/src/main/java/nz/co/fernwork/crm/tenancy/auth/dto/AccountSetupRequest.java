package nz.co.fernwork.crm.tenancy.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The token of a set-up link and the first password (docs/adr/0017); the password rules are checked on the server. */
public record AccountSetupRequest(
        @NotBlank @Size(max = 100) String token,
        @NotBlank @Size(max = 200) String password) {}
