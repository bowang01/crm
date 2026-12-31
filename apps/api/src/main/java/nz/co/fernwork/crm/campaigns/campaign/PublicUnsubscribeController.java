package nz.co.fernwork.crm.campaigns.campaign;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.campaign.dto.UnsubscribePageResponse;
import nz.co.fernwork.crm.campaigns.campaign.dto.UnsubscribeRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public/unsubscribe")
class PublicUnsubscribeController {
    private final CampaignUnsubscribeService campaignUnsubscribeService;

    PublicUnsubscribeController(CampaignUnsubscribeService campaignUnsubscribeService) {
        this.campaignUnsubscribeService = campaignUnsubscribeService;
    }

    @GetMapping
    ResponseEntity<UnsubscribePageResponse> getUnsubscribePage(@RequestParam UUID token) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new UnsubscribePageResponse(campaignUnsubscribeService.business(token)));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unsubscribeFromCampaigns(@Valid @RequestBody UnsubscribeRequest body) {
        campaignUnsubscribeService.unsubscribe(body.token());
    }

    @GetMapping("/one-click")
    ResponseEntity<Void> openUnsubscribeLink(@RequestParam UUID token) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .location(URI.create("/unsubscribe#token=" + token))
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .build();
    }

    @PostMapping(
            path = "/one-click",
            consumes = {MediaType.APPLICATION_FORM_URLENCODED_VALUE, MediaType.MULTIPART_FORM_DATA_VALUE})
    @ResponseStatus(HttpStatus.OK)
    void oneClickCampaignUnsubscribe(
            @RequestParam UUID token,
            @RequestParam(name = "List-Unsubscribe") @Pattern(regexp = "One-Click") String confirmation) {
        campaignUnsubscribeService.unsubscribe(token);
    }
}
