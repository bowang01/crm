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
import nz.co.fernwork.crm.activities.meeting.MeetingType;

/** The new details of a planned meeting, with the version the change is based on. Left out means none. */
public record UpdateMeetingRequest(
        @Schema(requiredMode = REQUIRED) @NotNull MeetingType type,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 300)
        String title,

        @Schema(requiredMode = REQUIRED) @NotNull Instant startsAt,
        @Schema(requiredMode = REQUIRED) int durationMinutes,
        Optional<@Size(max = 500) String> place,
        Optional<@Size(max = 50) List<@NotBlank @Email @Size(max = 254) String>> attendees,
        Optional<@Size(max = 5000) String> note,
        @Schema(requiredMode = REQUIRED) int version) {}
