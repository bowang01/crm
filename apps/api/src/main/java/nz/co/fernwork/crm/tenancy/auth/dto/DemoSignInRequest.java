package nz.co.fernwork.crm.tenancy.auth.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import nz.co.fernwork.crm.tenancy.demo.DemoRole;

/** Enters the demo business as the invented member with this role (docs/adr/0024). */
public record DemoSignInRequest(
        @Schema(requiredMode = REQUIRED) @NotNull DemoRole role) {}
