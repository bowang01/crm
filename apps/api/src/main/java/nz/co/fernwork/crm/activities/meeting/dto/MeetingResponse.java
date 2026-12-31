package nz.co.fernwork.crm.activities.meeting.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.meeting.CalendarSyncState;
import nz.co.fernwork.crm.activities.meeting.MeetingState;
import nz.co.fernwork.crm.activities.meeting.MeetingType;

/**
 * A meeting. joinUrl is the Teams link made with the Outlook event; calendarSyncState and calendarError tell
 * whether the event is in the owner's Outlook (docs/adr/0009). canEdit is true for whoever may change, save the result of or delete it. The lead or project
 * name is missing when the member may not open it.
 */
public record MeetingResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) MeetingType type,
        @Schema(requiredMode = REQUIRED) String title,
        @Schema(requiredMode = REQUIRED) Instant startsAt,
        @Schema(requiredMode = REQUIRED) int durationMinutes,
        Optional<String> place,
        @Schema(requiredMode = REQUIRED) List<String> attendees,
        Optional<String> note,
        @Schema(requiredMode = REQUIRED) MeetingState state,
        Optional<Instant> doneAt,
        @Schema(requiredMode = REQUIRED) UUID customerId,
        Optional<String> customerName,
        Optional<MeetingRecordResponse> lead,
        Optional<MeetingRecordResponse> project,
        Optional<MeetingPersonResponse> owner,
        @Schema(requiredMode = REQUIRED) boolean canEdit,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        Optional<String> joinUrl,
        @Schema(requiredMode = REQUIRED) CalendarSyncState calendarSyncState,
        Optional<String> calendarError,
        @Schema(requiredMode = REQUIRED) int version) {

    /** The lead or project of a meeting. */
    public record MeetingRecordResponse(
            @Schema(requiredMode = REQUIRED) UUID id, Optional<String> name) {}

    /** Who holds a meeting. */
    public record MeetingPersonResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
