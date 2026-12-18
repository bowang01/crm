package nz.co.fernwork.crm.settings.lifecyclestage;

import jakarta.validation.Valid;
import java.util.List;
import nz.co.fernwork.crm.settings.lifecyclestage.dto.LifecycleStageResponse;
import nz.co.fernwork.crm.settings.lifecyclestage.dto.SaveLifecycleStagesRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lead stages, project statuses and customer statuses. One kind is one small ordered set, so no paging. */
@RestController
@RequestMapping("/api/v1/lifecycle-stages")
class LifecycleStageController {

    private final LifecycleStageService lifecycleStageService;

    LifecycleStageController(LifecycleStageService lifecycleStageService) {
        this.lifecycleStageService = lifecycleStageService;
    }

    @GetMapping
    List<LifecycleStageResponse> listStages(@RequestParam StageKind kind) {
        return lifecycleStageService.list(kind);
    }

    /** Needs the role switch "settings". */
    @PutMapping
    List<LifecycleStageResponse> saveStages(
            @RequestParam StageKind kind, @Valid @RequestBody SaveLifecycleStagesRequest body) {
        return lifecycleStageService.save(kind, body);
    }
}
