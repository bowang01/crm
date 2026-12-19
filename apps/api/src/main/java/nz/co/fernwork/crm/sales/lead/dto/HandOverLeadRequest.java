package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * The member who takes an open lead over (user id), within the role's "hand over to" reach. The note, the
 * notification and moving open tasks and meetings along come in Sprint 7 and 8.
 */
public record HandOverLeadRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID toUserId,
        @Schema(requiredMode = REQUIRED) int version) {}
