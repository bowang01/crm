package nz.co.fernwork.crm.sales.project;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.project.dto.ChangeProjectStageRequest;
import nz.co.fernwork.crm.sales.project.dto.CreateProjectRequest;
import nz.co.fernwork.crm.sales.project.dto.HandOverProjectRequest;
import nz.co.fernwork.crm.sales.project.dto.ProjectBoardResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectListItemResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse;
import nz.co.fernwork.crm.sales.project.dto.UpdateProjectRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.SortDirection;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Projects within the member's access scope. */
@RestController
@RequestMapping("/api/v1/projects")
class ProjectController {

    private final ProjectService projectService;

    ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @GetMapping
    PageResponse<ProjectListItemResponse> listProjects(
            @RequestParam Optional<@Size(max = 100) String> q,
            @RequestParam Optional<UUID> stageId,
            @RequestParam Optional<ProjectState> state,
            @RequestParam Optional<UUID> ownerId,
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<Instant> completedFrom,
            @RequestParam(defaultValue = "CREATED") ProjectSort sort,
            @RequestParam(defaultValue = "DESC") SortDirection direction,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return projectService.list(
                new ProjectListFilter(q, stageId, state, ownerId, customerId, completedFrom, List.of()),
                sort,
                direction,
                new PageParams(page, pageSize));
    }

    /** The board: every status, each with its count, total and first cards; Completed shows recent ones. */
    @GetMapping("/board")
    ProjectBoardResponse getProjectBoard(
            @RequestParam Optional<@Size(max = 100) String> q, @RequestParam Optional<UUID> ownerId) {
        return projectService.board(ProjectListFilter.board(q, ownerId));
    }

    @GetMapping("/{id}")
    ProjectResponse getProject(@PathVariable UUID id) {
        return projectService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ProjectResponse createProject(@Valid @RequestBody CreateProjectRequest body) {
        return projectService.create(body);
    }

    @PutMapping("/{id}")
    ProjectResponse updateProject(@PathVariable UUID id, @Valid @RequestBody UpdateProjectRequest body) {
        return projectService.update(id, body);
    }

    /** A move to any status; Completed sets the completion time. */
    @PutMapping("/{id}/stage")
    ProjectResponse changeProjectStage(@PathVariable UUID id, @Valid @RequestBody ChangeProjectStageRequest body) {
        return projectService.changeStage(id, body);
    }

    @PostMapping("/{id}/hand-over")
    ProjectResponse handOverProject(@PathVariable UUID id, @Valid @RequestBody HandOverProjectRequest body) {
        return projectService.handOver(id, body);
    }
}
