package nz.co.fernwork.crm.invoicing.invoice;

import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The webhook of the Xero app (docs/adr/0015), outside the session. Xero posts invoice events signed with the
 * webhook key and wants 200 for a correctly signed body and 401 for any other, within 5 seconds. The body is read
 * as bytes because the signature covers the exact bytes sent; it is at most 1 MB (XeroWebhookWebConfiguration).
 */
@RestController
@RequestMapping(XeroWebhookController.PATH)
class XeroWebhookController {

    static final String PATH = "/api/v1/public/xero/webhook";

    private final XeroWebhookService xeroWebhookService;

    XeroWebhookController(XeroWebhookService xeroWebhookService) {
        this.xeroWebhookService = xeroWebhookService;
    }

    @PostMapping
    ResponseEntity<Void> receiveXeroWebhook(
            @RequestBody(required = false) byte[] body, @RequestHeader("x-xero-signature") Optional<String> signature) {
        boolean signed = xeroWebhookService.receive(body == null ? new byte[0] : body, signature);
        return ResponseEntity.status(signed ? HttpStatus.OK : HttpStatus.UNAUTHORIZED)
                .build();
    }
}
