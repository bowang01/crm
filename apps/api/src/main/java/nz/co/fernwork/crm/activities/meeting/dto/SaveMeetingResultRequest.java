package nz.co.fernwork.crm.activities.meeting.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * What came out of the meeting. It is saved as an activity on the same record (a site visit becomes a visit,
 * a phone call a call, a Teams meeting a note) and marks the meeting as done.
 */
public record SaveMeetingResultRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 10000)
        String content,

        @Schema(requiredMode = REQUIRED) int version) {}
