package nz.co.fernwork.crm.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.pool.dto.DiscardPoolEnquiryRequest;
import nz.co.fernwork.crm.pool.dto.PoolEnquiryResponse;
import nz.co.fernwork.crm.pool.dto.PoolSummaryResponse;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The pool for members whose role has the switch "use the pool". */
@RestController
@RequestMapping("/api/v1/pool")
class PoolController {

    private final PoolService poolService;

    PoolController(PoolService poolService) {
        this.poolService = poolService;
    }

    /** The open enquiries, the newest first. q searches name, company, email, phone and message. */
    @GetMapping
    PageResponse<PoolEnquiryResponse> listPoolEnquiries(
            @RequestParam Optional<@Size(max = 100) String> q,
            @RequestParam Optional<UUID> sourceId,
            @RequestParam Optional<UUID> enquiryTypeId,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return poolService.listOpen(q, sourceId, enquiryTypeId, new PageParams(page, pageSize));
    }

    @GetMapping("/summary")
    PoolSummaryResponse getPoolSummary() {
        return poolService.summary();
    }

    @GetMapping("/{id}")
    PoolEnquiryResponse getPoolEnquiry(@PathVariable UUID id) {
        return poolService.get(id);
    }

    @PostMapping("/{id}/discard")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void discardPoolEnquiry(@PathVariable UUID id, @Valid @RequestBody DiscardPoolEnquiryRequest body) {
        poolService.discard(id, body.version());
    }
}
