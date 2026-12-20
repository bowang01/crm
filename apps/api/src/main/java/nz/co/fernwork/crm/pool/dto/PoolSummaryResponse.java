package nz.co.fernwork.crm.pool.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** How many enquiries wait in the pool, for the home page. */
public record PoolSummaryResponse(
        @Schema(requiredMode = REQUIRED) long openCount) {}
