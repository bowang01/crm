package nz.co.fernwork.crm.campaigns.campaign;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.campaign.dto.CampaignAudienceResponse;
import nz.co.fernwork.crm.campaigns.campaign.dto.CampaignRecipientResponse;
import nz.co.fernwork.crm.campaigns.campaign.dto.CampaignResponse;
import nz.co.fernwork.crm.campaigns.campaign.dto.ChangeCampaignScheduleRequest;
import nz.co.fernwork.crm.campaigns.campaign.dto.SaveCampaignRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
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

@RestController
@RequestMapping("/api/v1/campaigns")
class CampaignController {
    private final CampaignService campaignService;

    CampaignController(CampaignService campaignService) {
        this.campaignService = campaignService;
    }

    @GetMapping
    PageResponse<CampaignResponse> listCampaigns(
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return campaignService.list(new PageParams(page, pageSize));
    }

    @GetMapping("/{id}")
    CampaignResponse getCampaign(@PathVariable UUID id) {
        return campaignService.get(id);
    }

    @GetMapping("/audience")
    CampaignAudienceResponse previewCampaignAudience(
            @RequestParam UUID segmentId, @RequestParam Optional<UUID> campaignId) {
        return campaignService.preview(segmentId, campaignId);
    }

    @GetMapping("/{id}/recipients")
    PageResponse<CampaignRecipientResponse> listCampaignRecipients(
            @PathVariable UUID id,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return campaignService.recipients(id, new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CampaignResponse createCampaign(@Valid @RequestBody SaveCampaignRequest request) {
        return campaignService.create(request);
    }

    @PutMapping("/{id}")
    CampaignResponse updateCampaign(@PathVariable UUID id, @Valid @RequestBody SaveCampaignRequest request) {
        return campaignService.update(id, request);
    }

    @PostMapping("/{id}/schedule")
    CampaignResponse changeCampaignSchedule(
            @PathVariable UUID id, @Valid @RequestBody ChangeCampaignScheduleRequest request) {
        return campaignService.changeSchedule(id, request);
    }
}
