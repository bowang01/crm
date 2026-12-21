package nz.co.fernwork.crm.messaging.message;

import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * Where the email and SMS providers report delivery (docs/adr/0007-email-sms-and-inbox.md). No session and no
 * CSRF token; each request carries its own proof, checked in MessageDeliveryNewsService.
 */
@RestController
@RequestMapping("/api/v1/public/messages")
class PublicMessageController {

    private final MessageDeliveryNewsService messageDeliveryNewsService;

    PublicMessageController(MessageDeliveryNewsService messageDeliveryNewsService) {
        this.messageDeliveryNewsService = messageDeliveryNewsService;
    }

    @PostMapping(path = "/email-events", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.OK)
    void receiveEmailEvent(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody JsonNode event) {
        messageDeliveryNewsService.emailEvent(authorization, event);
    }

    @PostMapping(path = "/sms-status", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    @ResponseStatus(HttpStatus.OK)
    void receiveSmsStatus(
            @RequestHeader(value = "X-Twilio-Signature", required = false) String signature,
            @RequestParam Map<String, String> fields) {
        messageDeliveryNewsService.smsStatus(signature, fields);
    }
}
