package nz.co.fernwork.crm.activities.task;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.task.dto.ChangeTaskStatusRequest;
import nz.co.fernwork.crm.activities.task.dto.CreateTaskRequest;
import nz.co.fernwork.crm.activities.task.dto.TaskResponse;
import nz.co.fernwork.crm.activities.task.dto.UpdateTaskRequest;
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

/** Tasks on customers, leads and projects the member may open, and the tasks assigned to the member. */
@RestController
@RequestMapping("/api/v1/tasks")
class TaskController {

    private final TaskService taskService;

    TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    /**
     * The tasks of one customer (those on no lead or project), lead or project when one id is given; with
     * none, the tasks assigned to the member (My tasks). Open ones first, by due date.
     */
    @GetMapping
    PageResponse<TaskResponse> listTasks(
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId,
            @RequestParam Optional<TaskStatus> status,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return taskService.list(customerId, leadId, projectId, status, new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    TaskResponse createTask(@Valid @RequestBody CreateTaskRequest body) {
        return taskService.create(body);
    }

    @PutMapping("/{id}")
    TaskResponse updateTask(@PathVariable UUID id, @Valid @RequestBody UpdateTaskRequest body) {
        return taskService.update(id, body);
    }

    /** Marks a task done, or open again. */
    @PutMapping("/{id}/status")
    TaskResponse changeTaskStatus(@PathVariable UUID id, @Valid @RequestBody ChangeTaskStatusRequest body) {
        return taskService.changeStatus(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTask(@PathVariable UUID id) {
        taskService.delete(id);
    }
}
