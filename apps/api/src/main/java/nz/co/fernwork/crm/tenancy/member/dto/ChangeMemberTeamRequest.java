package nz.co.fernwork.crm.tenancy.member.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** The team the member joins, none to leave every team; version is that of the membership as the list showed it. */
public record ChangeMemberTeamRequest(
        Optional<UUID> teamId,
        @Schema(requiredMode = REQUIRED) int version) {

    /** A missing teamId arrives as null: no team. */
    public ChangeMemberTeamRequest {
        teamId = Objects.requireNonNullElse(teamId, Optional.empty());
    }
}
