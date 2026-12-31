package nz.co.fernwork.crm.tenancy.member.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.tenancy.member.MembershipStatus;

/**
 * A member as the members list of the settings shows it, for those who manage members. id is the user id; version is
 * that of the membership, sent back when the role changes.
 */
public record ManagedMemberResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        @Schema(requiredMode = REQUIRED) String email,
        @Schema(requiredMode = REQUIRED) UUID roleId,
        @Schema(requiredMode = REQUIRED) String roleName,

        @Schema(description = "The fixed Admin role", requiredMode = REQUIRED)
        boolean admin,

        Optional<MemberResponse.MemberTeamResponse> team,
        @Schema(requiredMode = REQUIRED) MembershipStatus status,
        @Schema(requiredMode = REQUIRED) int version) {}
