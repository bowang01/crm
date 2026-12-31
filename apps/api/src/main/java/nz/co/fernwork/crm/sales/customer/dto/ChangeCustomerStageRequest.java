package nz.co.fernwork.crm.sales.customer.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** A customer status of the tenant, chosen by hand. */
public record ChangeCustomerStageRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID stageId,
        @Schema(requiredMode = REQUIRED) int version) {}
