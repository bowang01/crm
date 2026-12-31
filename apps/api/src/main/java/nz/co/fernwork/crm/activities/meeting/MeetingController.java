package nz.co.fernwork.crm.activities.meeting;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.meeting.dto.CreateMeetingRequest;
import nz.co.fernwork.crm.activities.meeting.dto.MeetingResponse;
import nz.co.fernwork.crm.activities.meeting.dto.SaveMeetingResultRequest;
import nz.co.fernwork.crm.activities.meeting.dto.UpdateMeetingRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Meetings on customers, leads and projects the member may open, and the meetings the member holds. */
@RestController
@RequestMapping("/api/v1/meetings")
class MeetingController {

    private final MeetingService meetingService;

    MeetingController(MeetingService meetingService) {
        this.meetingService = meetingService;
    }

    /**
     * The meetings of one customer (those on no lead or project), lead or project when one id is given; with
     * none, the meetings the member holds. Planned ones first, the soonest first. from and to (ISO
     * 8601) keep only the meetings that start in that time.
     */
    @GetMapping
    PageResponse<MeetingResponse> listMeetings(
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId,
            @RequestParam Optional<MeetingState> state,
            @RequestParam Optional<Instant> from,
            @RequestParam Optional<Instant> to,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return meetingService.list(customerId, leadId, projectId, state, from, to, new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    MeetingResponse createMeeting(@Valid @RequestBody CreateMeetingRequest body) {
        return meetingService.create(body);
    }

    /** Changes a planned meeting. */
    @PutMapping("/{id}")
    MeetingResponse updateMeeting(@PathVariable UUID id, @Valid @RequestBody UpdateMeetingRequest body) {
        return meetingService.update(id, body);
    }

    /** Saves what came out of the meeting as an activity and marks it done. */
    @PostMapping("/{id}/result")
    MeetingResponse saveMeetingResult(@PathVariable UUID id, @Valid @RequestBody SaveMeetingResultRequest body) {
        return meetingService.saveResult(id, body);
    }

    /** Tries again to write a meeting that failed to reach the owner's Outlook calendar. */
    @PostMapping("/{id}/calendar-sync")
    MeetingResponse retryMeetingCalendarSync(@PathVariable UUID id) {
        return meetingService.retryCalendarSync(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteMeeting(@PathVariable UUID id) {
        meetingService.delete(id);
    }
}
