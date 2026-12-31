package nz.co.fernwork.crm.campaigns.segment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.segment.dto.AudienceResponse;
import nz.co.fernwork.crm.campaigns.segment.dto.CreateSegmentRequest;
import nz.co.fernwork.crm.campaigns.segment.dto.SegmentResponse;
import nz.co.fernwork.crm.campaigns.segment.dto.SegmentRuleRequest;
import nz.co.fernwork.crm.campaigns.segment.dto.UpdateSegmentRequest;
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

/** Needs the role switch "use campaigns". */
@RestController
@RequestMapping("/api/v1/segments")
class SegmentController {

    private final SegmentService segmentService;

    SegmentController(SegmentService segmentService) {
        this.segmentService = segmentService;
    }

    @GetMapping
    PageResponse<SegmentResponse> listSegments(
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize,
            @RequestParam(required = false) @Size(max = 100) String q) {
        return segmentService.list(new PageParams(page, pageSize), Optional.ofNullable(q));
    }

    @GetMapping("/{id}")
    SegmentResponse getSegment(@PathVariable UUID id) {
        return segmentService.get(id);
    }

    /** Who a rule would pick, without saving it. */
    @PostMapping("/preview")
    AudienceResponse previewSegment(@Valid @RequestBody SegmentRuleRequest body) {
        return segmentService.preview(body);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SegmentResponse createSegment(@Valid @RequestBody CreateSegmentRequest body) {
        return segmentService.create(body);
    }

    @PutMapping("/{id}")
    SegmentResponse updateSegment(@PathVariable UUID id, @Valid @RequestBody UpdateSegmentRequest body) {
        return segmentService.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteSegment(@PathVariable UUID id) {
        segmentService.delete(id);
    }
}
