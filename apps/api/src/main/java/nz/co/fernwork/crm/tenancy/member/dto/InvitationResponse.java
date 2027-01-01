package nz.co.fernwork.crm.tenancy.member.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;

/**
 * An invitation just sent (docs/adr/0022-member-invitations.md). setupToken is shown once and not stored: the app
 * builds the set-up link from it. Empty when the person already has a password and simply signs in.
 */
public record InvitationResponse(
        @Schema(description = "The invited user", requiredMode = REQUIRED)
        UUID userId,

        @Schema(
                description = "Whether the email was handed to the provider; when false, send the link another way",
                requiredMode = REQUIRED)
        boolean emailSent,

        Optional<String> setupToken) {}
