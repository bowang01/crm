package nz.co.fernwork.crm.sales.customer.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * The member who takes the customer over (user id), within the role's "hand over to" reach. The note,
 * the notification of the new owner and moving open leads and projects along come in later sprints.
 */
public record HandOverCustomerRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID toUserId,
        @Schema(requiredMode = REQUIRED) int version) {}
