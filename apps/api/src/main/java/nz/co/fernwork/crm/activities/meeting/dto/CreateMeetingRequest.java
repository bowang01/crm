package nz.co.fernwork.crm.activities.meeting.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.meeting.MeetingType;

/**
 * A meeting on exactly one of a customer, a lead and a project. The member who adds it holds it. Invited
 * people are email addresses; the CRM does not send invitations yet.
 */
public record CreateMeetingRequest(
        Optional<UUID> customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,
        @Schema(requiredMode = REQUIRED) @NotNull MeetingType type,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 300)
        String title,

        @Schema(requiredMode = REQUIRED) @NotNull Instant startsAt,
        @Schema(requiredMode = REQUIRED) int durationMinutes,
        Optional<@Size(max = 500) String> place,
        Optional<@Size(max = 50) List<@NotBlank @Email @Size(max = 254) String>> attendees,
        Optional<@Size(max = 5000) String> note) {}
