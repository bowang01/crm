package nz.co.fernwork.crm.pool;

import jakarta.servlet.http.HttpServletRequest;
import nz.co.fernwork.crm.pool.dto.PublicEnquiryRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public intake address of the pool (docs/adr/0006-pool-intake.md): no session, no CSRF token, the
 * key in the path decides the tenant and the source. The answer is 202 with an empty body, also for a
 * robot that filled the honeypot.
 */
@RestController
@RequestMapping("/api/v1/public/enquiries")
class PoolIntakeController {

    private final PoolIntakeService poolIntakeService;

    PoolIntakeController(PoolIntakeService poolIntakeService) {
        this.poolIntakeService = poolIntakeService;
    }

    @PostMapping(path = "/{key}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    void sendEnquiry(@PathVariable String key, @RequestBody PublicEnquiryRequest body, HttpServletRequest request) {
        poolIntakeService.accept(key, body, request.getRemoteAddr());
    }

    /** A plain HTML form posted straight to the address. */
    @PostMapping(path = "/{key}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    void sendEnquiryForm(
            @PathVariable String key, @ModelAttribute PublicEnquiryRequest body, HttpServletRequest request) {
        poolIntakeService.accept(key, body, request.getRemoteAddr());
    }
}
