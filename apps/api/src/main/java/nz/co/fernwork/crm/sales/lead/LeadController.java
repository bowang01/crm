package nz.co.fernwork.crm.sales.lead;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.dto.MarkPrivacyNotifiedRequest;
import nz.co.fernwork.crm.sales.lead.dto.ChangeLeadStageRequest;
import nz.co.fernwork.crm.sales.lead.dto.CreateLeadRequest;
import nz.co.fernwork.crm.sales.lead.dto.HandOverLeadRequest;
import nz.co.fernwork.crm.sales.lead.dto.LeadBoardResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadListItemResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadStageHistoryResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadSummaryResponse;
import nz.co.fernwork.crm.sales.lead.dto.UpdateLeadRequest;
import nz.co.fernwork.crm.sales.lead.dto.WinLeadRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.SortDirection;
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

/** Leads within the member's access scope. */
@RestController
@RequestMapping("/api/v1/leads")
class LeadController {

    private final LeadService leadService;
    private final LeadSummaryService leadSummaryService;

    LeadController(LeadService leadService, LeadSummaryService leadSummaryService) {
        this.leadService = leadService;
        this.leadSummaryService = leadSummaryService;
    }

    @GetMapping
    PageResponse<LeadListItemResponse> listLeads(
            @RequestParam Optional<@Size(max = 100) String> q,
            @RequestParam Optional<UUID> stageId,
            @RequestParam Optional<LeadState> state,
            @RequestParam Optional<Boolean> hasQuote,
            @RequestParam Optional<UUID> sourceId,
            @RequestParam Optional<UUID> ownerId,
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<Instant> closedFrom,
            @RequestParam(defaultValue = "CREATED") LeadSort sort,
            @RequestParam(defaultValue = "DESC") SortDirection direction,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return leadService.list(
                new LeadListFilter(q, stageId, state, hasQuote, sourceId, ownerId, customerId, closedFrom),
                sort,
                direction,
                new PageParams(page, pageSize));
    }

    /** The board: open stages and recent wins, each with its count, total and first cards. */
    @GetMapping("/board")
    LeadBoardResponse getLeadBoard(
            @RequestParam Optional<@Size(max = 100) String> q,
            @RequestParam Optional<UUID> sourceId,
            @RequestParam Optional<UUID> ownerId) {
        return leadService.board(LeadListFilter.board(q, sourceId, ownerId));
    }

    /** The figures of the home page over the leads the member may open. */
    @GetMapping("/summary")
    LeadSummaryResponse getLeadSummary() {
        return leadSummaryService.get();
    }

    @GetMapping("/{id}")
    LeadResponse getLead(@PathVariable UUID id) {
        return leadService.get(id);
    }

    @GetMapping("/{id}/stage-history")
    PageResponse<LeadStageHistoryResponse> listLeadStageHistory(
            @PathVariable UUID id,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return leadService.history(id, new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    LeadResponse createLead(@Valid @RequestBody CreateLeadRequest body) {
        return leadService.create(body);
    }

    /**
     * Claims an open pool enquiry in one click: a lead of the member, made from what the enquiry holds. Needs the
     * switch "use the pool"; CONFLICT when a colleague was first; VALIDATION_FAILED when neither the enquiry nor its
     * source names an enquiry type (use the new-lead form then).
     */
    @PostMapping("/from-pool/{enquiryId}")
    @ResponseStatus(HttpStatus.CREATED)
    LeadResponse claimPoolEnquiry(@PathVariable UUID enquiryId) {
        return leadService.claimFromPool(enquiryId);
    }

    @PutMapping("/{id}")
    LeadResponse updateLead(@PathVariable UUID id, @Valid @RequestBody UpdateLeadRequest body) {
        return leadService.update(id, body);
    }

    /** A normal move: the next stage, Lost or Disqualified. */
    @PutMapping("/{id}/stage")
    LeadResponse changeLeadStage(@PathVariable UUID id, @Valid @RequestBody ChangeLeadStageRequest body) {
        return leadService.changeStage(id, body);
    }

    /** Wins an open lead: creates its project and moves the customer to the won status. */
    @PostMapping("/{id}/win")
    LeadResponse winLead(@PathVariable UUID id, @Valid @RequestBody WinLeadRequest body) {
        return leadService.win(id, body);
    }

    @PostMapping("/{id}/hand-over")
    LeadResponse handOverLead(@PathVariable UUID id, @Valid @RequestBody HandOverLeadRequest body) {
        return leadService.handOver(id, body);
    }

    /** The person was told (IPP3A); their customer and its other pending leads are marked too. */
    @PostMapping("/{id}/privacy-notified")
    LeadResponse markLeadPrivacyNotified(@PathVariable UUID id, @Valid @RequestBody MarkPrivacyNotifiedRequest body) {
        return leadService.markPrivacyNotified(id, body);
    }

    /** Soft delete (role switch "delete"); a won lead cannot be deleted. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteLead(@PathVariable UUID id) {
        leadService.delete(id);
    }

    /** A correction to any other stage (role switch "correct"); written to the audit log. */
    @PostMapping("/{id}/stage-correction")
    LeadResponse correctLeadStage(@PathVariable UUID id, @Valid @RequestBody ChangeLeadStageRequest body) {
        return leadService.correctStage(id, body);
    }
}
