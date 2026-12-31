package nz.co.fernwork.crm.pool.google;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import nz.co.fernwork.crm.pool.PlatformLead;
import nz.co.fernwork.crm.pool.PoolIntakeService;
import nz.co.fernwork.crm.pool.google.dto.GoogleLeadRequest;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The webhook of Google Ads lead forms (docs/adr/0013-lead-ad-intake.md). One address for every business: the key
 * in the body (google_key, the intake key of a platform source) decides the tenant and the source, so the key is
 * never in an address or an access log. Only a platform source takes lead ads. Google wants 200 with {}; a 4xx answer
 * is not sent again, a 5xx is, so a rate limit answers 503. A lead delivered twice, or a test lead sent again, is
 * answered 200 and stored once.
 */
@RestController
@RequestMapping("/api/v1/public/google-leads")
class GoogleLeadController {

    private final PoolIntakeService poolIntakeService;

    GoogleLeadController(PoolIntakeService poolIntakeService) {
        this.poolIntakeService = poolIntakeService;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Map<String, Object>> receiveGoogleLead(
            @Valid @RequestBody GoogleLeadRequest body, HttpServletRequest request) {
        PlatformLead lead = PlatformLead.of(GoogleLeads.toSent(body))
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "A lead needs an email or a phone"));
        PoolIntakeService.PlatformLeadResult result;
        try {
            result = poolIntakeService.acceptPlatformLead(body.googleKey().strip(), lead, request.getRemoteAddr());
        } catch (CrmException e) {
            if (e.code() == ErrorCode.TOO_MANY_REQUESTS) {
                // Google sends a lead again after a 5xx answer, never after a 4xx one: a limit must not lose it
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .header(HttpHeaders.RETRY_AFTER, "60")
                        .body(Map.of("message", "Too many leads at once; send it again later"));
            }
            throw e;
        }
        // A hidden or non-platform source is answered like a wrong key: nothing tells a caller which keys exist
        if (result == PoolIntakeService.PlatformLeadResult.SOURCE_GONE) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        return ResponseEntity.ok(Map.of());
    }
}
