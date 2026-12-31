package nz.co.fernwork.crm.activities.activity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.activity.dto.ActivityResponse;
import nz.co.fernwork.crm.activities.activity.dto.CreateActivityRequest;
import nz.co.fernwork.crm.activities.activity.dto.MentionableResponse;
import nz.co.fernwork.crm.activities.activity.dto.UpdateActivityRequest;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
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

/** Activities on customers, leads and projects the member may open. */
@RestController
@RequestMapping("/api/v1/activities")
class ActivityController {

    private final ActivityService activityService;

    ActivityController(ActivityService activityService) {
        this.activityService = activityService;
    }

    /** The activities of one customer (those on no lead or project), lead or project; give exactly one id. */
    @GetMapping
    PageResponse<ActivityResponse> listActivities(
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return activityService.list(new Subject(customerId, leadId, projectId), new PageParams(page, pageSize));
    }

    /** The colleagues who may open one customer, lead or project, to tell about a note on it. */
    @GetMapping("/mentionable")
    PageResponse<MentionableResponse> listMentionable(
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId,
            @RequestParam Optional<@Size(max = 100) String> q,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return activityService.mentionable(
                new Subject(customerId, leadId, projectId), q, new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ActivityResponse createActivity(@Valid @RequestBody CreateActivityRequest body) {
        return activityService.create(body);
    }

    @PutMapping("/{id}")
    ActivityResponse updateActivity(@PathVariable UUID id, @Valid @RequestBody UpdateActivityRequest body) {
        return activityService.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteActivity(@PathVariable UUID id) {
        activityService.delete(id);
    }
}
