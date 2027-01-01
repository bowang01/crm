package nz.co.fernwork.crm.tenancy.auth.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** Whether the landing page offers the demo business (docs/adr/0024). */
public record DemoResponse(@Schema(requiredMode = REQUIRED) boolean enabled) {}
