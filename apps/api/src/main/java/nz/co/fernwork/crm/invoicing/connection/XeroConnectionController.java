package nz.co.fernwork.crm.invoicing.connection;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import nz.co.fernwork.crm.invoicing.connection.XeroConnectionService.Started;
import nz.co.fernwork.crm.invoicing.connection.dto.StartXeroConnectionResponse;
import nz.co.fernwork.crm.invoicing.connection.dto.UpdateXeroSettingsRequest;
import nz.co.fernwork.crm.invoicing.connection.dto.XeroConnectionResponse;
import nz.co.fernwork.crm.invoicing.provider.XeroException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Connecting the business's Xero organisation (docs/adr/0009). */
@RestController
@RequestMapping("/api/v1/integrations/xero")
class XeroConnectionController {

    private static final Logger LOG = LoggerFactory.getLogger(XeroConnectionController.class);

    private static final String STATE_ATTRIBUTE = "xero.oauth.state";
    private static final String BINDING_ATTRIBUTE = "xero.oauth.binding";

    private final XeroConnectionService xeroConnectionService;
    private final String publicBaseUrl;

    XeroConnectionController(
            XeroConnectionService xeroConnectionService, @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.xeroConnectionService = xeroConnectionService;
        this.publicBaseUrl = publicBaseUrl.strip().replaceAll("/+$", "");
    }

    @GetMapping
    XeroConnectionResponse getXeroConnection() {
        return xeroConnectionService.status();
    }

    /** Starts connecting: the answer is the address to send the admin to. */
    @PostMapping("/connect")
    StartXeroConnectionResponse startXeroConnection(HttpSession session) {
        Started started = xeroConnectionService.begin();
        session.setAttribute(STATE_ATTRIBUTE, started.state());
        session.setAttribute(BINDING_ATTRIBUTE, started.binding());
        return new StartXeroConnectionResponse(started.authorizationUrl());
    }

    @PutMapping
    XeroConnectionResponse updateXeroSettings(@Valid @RequestBody UpdateXeroSettingsRequest body) {
        return xeroConnectionService.updateSettings(body);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disconnectXero() {
        xeroConnectionService.disconnect();
    }

    /**
     * Where Xero sends the admin back. It needs the session that started the connection, which holds the
     * state. Always answers with a redirect to the Xero settings page.
     */
    @GetMapping("/callback")
    ResponseEntity<Void> finishXeroConnection(
            @RequestParam Optional<String> code,
            @RequestParam Optional<String> state,
            @RequestParam Optional<String> error,
            HttpSession session) {
        String expectedState = (String) session.getAttribute(STATE_ATTRIBUTE);
        String binding = (String) session.getAttribute(BINDING_ATTRIBUTE);
        session.removeAttribute(STATE_ATTRIBUTE);
        session.removeAttribute(BINDING_ATTRIBUTE);
        boolean ok = false;
        if (error.isEmpty()
                && code.isPresent()
                && state.isPresent()
                && expectedState != null
                && binding != null
                && MessageDigest.isEqual(
                        expectedState.getBytes(StandardCharsets.UTF_8),
                        state.get().getBytes(StandardCharsets.UTF_8))) {
            try {
                xeroConnectionService.complete(code.get(), binding);
                ok = true;
            } catch (XeroException e) {
                LOG.warn("Xero connection failed (code {})", e.code());
            } catch (RuntimeException e) {
                LOG.warn("Xero connection failed: {}", e.getClass().getSimpleName());
            }
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(
                        HttpHeaders.LOCATION,
                        URI.create(publicBaseUrl + "/settings/xero?xero=" + (ok ? "connected" : "failed"))
                                .toString())
                .build();
    }
}
