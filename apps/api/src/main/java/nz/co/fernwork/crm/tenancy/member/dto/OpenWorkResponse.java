package nz.co.fernwork.crm.tenancy.member.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The open work of a member that moves to the successor when they are deactivated: customers, open leads,
 * unfinished projects, open tasks and planned meetings.
 */
public record OpenWorkResponse(
        @Schema(requiredMode = REQUIRED) long customers,
        @Schema(requiredMode = REQUIRED) long leads,
        @Schema(requiredMode = REQUIRED) long projects,
        @Schema(requiredMode = REQUIRED) long tasks,
        @Schema(requiredMode = REQUIRED) long meetings) {}
