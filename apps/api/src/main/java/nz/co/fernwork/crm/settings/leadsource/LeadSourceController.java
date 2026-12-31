package nz.co.fernwork.crm.settings.leadsource;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.leadsource.dto.ChangeAssignmentRequest;
import nz.co.fernwork.crm.settings.leadsource.dto.CreateLeadSourceRequest;
import nz.co.fernwork.crm.settings.leadsource.dto.LeadSourceResponse;
import nz.co.fernwork.crm.settings.leadsource.dto.ReplaceIntakeKeyRequest;
import nz.co.fernwork.crm.settings.leadsource.dto.UpdateLeadSourceRequest;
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

/** Every member reads the sources; changes need the role switch "settings". */
@RestController
@RequestMapping("/api/v1/lead-sources")
class LeadSourceController {

    private final LeadSourceService leadSourceService;

    LeadSourceController(LeadSourceService leadSourceService) {
        this.leadSourceService = leadSourceService;
    }

    @GetMapping
    PageResponse<LeadSourceResponse> listLeadSources(
            @RequestParam Optional<Boolean> active,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return leadSourceService.list(active, new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    LeadSourceResponse createLeadSource(@Valid @RequestBody CreateLeadSourceRequest body) {
        return leadSourceService.create(body);
    }

    @PutMapping("/{id}")
    LeadSourceResponse updateLeadSource(@PathVariable UUID id, @Valid @RequestBody UpdateLeadSourceRequest body) {
        return leadSourceService.update(id, body);
    }

    /** Replaces the key of the intake address (docs/adr/0006-pool-intake.md); the old address stops working. */
    @PostMapping("/{id}/intake-key")
    LeadSourceResponse replaceIntakeKey(@PathVariable UUID id, @Valid @RequestBody ReplaceIntakeKeyRequest body) {
        return leadSourceService.replaceIntakeKey(id, body.version());
    }

    /**
     * How the pool enquiries of a website or platform source are assigned: left in the pool, or given to one member
     * at once (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md).
     */
    @PutMapping("/{id}/assignment")
    LeadSourceResponse changeLeadSourceAssignment(
            @PathVariable UUID id, @Valid @RequestBody ChangeAssignmentRequest body) {
        return leadSourceService.changeAssignment(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteLeadSource(@PathVariable UUID id) {
        leadSourceService.delete(id);
    }
}
