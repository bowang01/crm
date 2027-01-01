package nz.co.fernwork.crm.tenancy.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Invites somebody to the business with a role (docs/adr/0022-member-invitations.md). */
public record InviteMemberRequest(
        @Schema(description = "Used when the person has no account yet; an existing account keeps its name")
        @NotBlank
        @Size(max = 200)
        String name,

        @NotBlank @Email @Size(max = 256) String email,
        @NotNull UUID roleId,

        @Schema(description = "The team the person joins; none leaves them without a team")
        Optional<UUID> teamId) {

    /** A missing teamId arrives as null: no team. */
    public InviteMemberRequest {
        teamId = Objects.requireNonNullElse(teamId, Optional.empty());
    }
}
