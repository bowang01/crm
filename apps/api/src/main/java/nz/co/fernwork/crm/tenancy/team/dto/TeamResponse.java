package nz.co.fernwork.crm.tenancy.team.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** A team with how many members it has (invited and deactivated included) and whether it lacks a manager. */
public record TeamResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,

        @Schema(description = "Members of the team, invited and deactivated ones included", requiredMode = REQUIRED)
        long memberCount,

        @Schema(
                description = "The team has active members, but none whose role works with the records of a team",
                requiredMode = REQUIRED)
        boolean noManager,

        @Schema(requiredMode = REQUIRED) int version) {}
