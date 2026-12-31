package nz.co.fernwork.crm.tenancy.platform.dto;

import jakarta.validation.constraints.NotNull;
import nz.co.fernwork.crm.tenancy.tenant.TenantStatus;

/** Moves a business between trial, active and suspended (docs/adr/0017). */
public record ChangeTenantStatusRequest(@NotNull TenantStatus status) {}
