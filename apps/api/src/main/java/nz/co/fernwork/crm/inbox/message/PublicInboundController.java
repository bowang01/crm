package nz.co.fernwork.crm.inbox.message;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * Where the mail provider posts the mail it received (docs/adr/0007-email-sms-and-inbox.md). No session and no
 * CSRF token; the request carries its own proof. The answer is 200 with an empty body, also for mail that was dropped.
 */
@RestController
@RequestMapping("/api/v1/public/inbound")
class PublicInboundController {

    private final InboundMailService inboundMailService;

    PublicInboundController(InboundMailService inboundMailService) {
        this.inboundMailService = inboundMailService;
    }

    @PostMapping(path = "/email", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.OK)
    void receiveEmail(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody JsonNode mail) {
        inboundMailService.accept(authorization, mail);
    }
}
