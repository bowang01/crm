package nz.co.fernwork.crm.delivery.checklist;

import jakarta.validation.Valid;
import java.util.UUID;
import nz.co.fernwork.crm.delivery.checklist.dto.ChecklistResponse;
import nz.co.fernwork.crm.delivery.checklist.dto.ReopenChecklistRequest;
import nz.co.fernwork.crm.delivery.checklist.dto.SaveChecklistRequest;
import nz.co.fernwork.crm.delivery.checklist.dto.SignChecklistRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The checklist of a project, for whoever may open the project (docs/adr/0010-delivery-wrap-up.md). */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/checklist")
class ChecklistController {

    private final ChecklistService checklistService;

    ChecklistController(ChecklistService checklistService) {
        this.checklistService = checklistService;
    }

    @GetMapping
    ChecklistResponse getChecklist(@PathVariable UUID projectId) {
        return checklistService.get(projectId);
    }

    /** Saves the whole list; the first save makes the checklist. */
    @PutMapping
    ChecklistResponse saveChecklist(@PathVariable UUID projectId, @Valid @RequestBody SaveChecklistRequest body) {
        return checklistService.save(projectId, body);
    }

    /** The customer signs off, on the member's device. */
    @PostMapping("/sign")
    ChecklistResponse signChecklist(@PathVariable UUID projectId, @Valid @RequestBody SignChecklistRequest body) {
        return checklistService.sign(projectId, body);
    }

    /** Takes the sign-off back. */
    @PostMapping("/reopen")
    ChecklistResponse reopenChecklist(@PathVariable UUID projectId, @Valid @RequestBody ReopenChecklistRequest body) {
        return checklistService.reopen(projectId, body);
    }
}
