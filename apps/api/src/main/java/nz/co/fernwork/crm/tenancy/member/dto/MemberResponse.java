package nz.co.fernwork.crm.tenancy.member.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;

/**
 * An active member of the tenant, to choose as owner or to filter by. id is the user id. acceptingWork false: the
 * member has paused automatic pool assignments.
 */
public record MemberResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<MemberTeamResponse> team,
        @Schema(requiredMode = REQUIRED) boolean acceptingWork) {

    public record MemberTeamResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
