package nz.co.fernwork.crm.sales.customer.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;

/**
 * The member who takes the customer over (user id), within the role's "hand over to" reach. With
 * moveOpenLeads the open leads of the old owner on this customer move along. The open tasks and planned
 * meetings of the old owner move along, the note is saved on the customer and the new owner is told.
 * Moving projects along comes in a later sprint.
 */
public record HandOverCustomerRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID toUserId,
        Optional<Boolean> moveOpenLeads,
        Optional<@Size(max = 2000) String> note,
        @Schema(requiredMode = REQUIRED) int version) {}
