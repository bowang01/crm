package nz.co.fernwork.crm.pool.meta;

import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The webhook of the Meta app (docs/adr/0013-lead-ad-intake.md), outside the session. Meta checks the address with a
 * GET when the webhook is set up, and posts lead events signed with the app secret. The body is read as bytes because
 * the signature covers the exact bytes sent.
 */
@RestController
@RequestMapping("/api/v1/public/meta/webhook")
class MetaWebhookController {

    private final MetaWebhookService metaWebhookService;

    MetaWebhookController(MetaWebhookService metaWebhookService) {
        this.metaWebhookService = metaWebhookService;
    }

    @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
    String verifyMetaWebhook(
            @RequestParam("hub.mode") Optional<String> mode,
            @RequestParam("hub.verify_token") Optional<String> verifyToken,
            @RequestParam("hub.challenge") Optional<String> challenge) {
        return metaWebhookService.verify(mode, verifyToken, challenge);
    }

    @PostMapping
    void receiveMetaWebhook(
            @RequestBody byte[] body, @RequestHeader("X-Hub-Signature-256") Optional<String> signature) {
        metaWebhookService.receive(body, signature);
    }
}
