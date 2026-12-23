package nz.co.fernwork.crm.pool.meta;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import nz.co.fernwork.crm.pool.meta.MetaPageService.Started;
import nz.co.fernwork.crm.pool.meta.dto.CompleteMetaConnectionRequest;
import nz.co.fernwork.crm.pool.meta.dto.LinkMetaPageRequest;
import nz.co.fernwork.crm.pool.meta.dto.MetaConnectionResponse;
import nz.co.fernwork.crm.pool.meta.dto.StartMetaConnectionResponse;
import nz.co.fernwork.crm.pool.meta.provider.MetaException;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Connecting the business's Facebook Pages for lead ads (docs/adr/0013-lead-ad-intake.md). */
@RestController
@RequestMapping("/api/v1/integrations/meta")
class MetaPageController {

    private static final Logger LOG = LoggerFactory.getLogger(MetaPageController.class);

    private static final String STATE_ATTRIBUTE = "meta.oauth.state";
    private static final String BINDING_ATTRIBUTE = "meta.oauth.binding";

    private final MetaPageService metaPageService;

    MetaPageController(MetaPageService metaPageService) {
        this.metaPageService = metaPageService;
    }

    @GetMapping
    MetaConnectionResponse getMetaConnection() {
        return metaPageService.status();
    }

    /** Starts connecting: the answer is the address to send the admin to. */
    @PostMapping("/connect")
    StartMetaConnectionResponse startMetaConnection(HttpSession session) {
        Started started = metaPageService.begin();
        session.setAttribute(STATE_ATTRIBUTE, started.state());
        session.setAttribute(BINDING_ATTRIBUTE, started.binding());
        return new StartMetaConnectionResponse(started.authorizationUrl());
    }

    /**
     * Finishes connecting. Facebook sends the admin back to the app's callback page, not to the API: that navigation
     * comes from facebook.com and may arrive without the session cookie. The page then posts the code and state here
     * from the app itself, with the session and the CSRF token. The state is used once, whatever the outcome.
     */
    @PostMapping("/complete")
    MetaConnectionResponse completeMetaConnection(
            @Valid @RequestBody CompleteMetaConnectionRequest body, HttpSession session) {
        String expectedState = (String) session.getAttribute(STATE_ATTRIBUTE);
        String binding = (String) session.getAttribute(BINDING_ATTRIBUTE);
        session.removeAttribute(STATE_ATTRIBUTE);
        session.removeAttribute(BINDING_ATTRIBUTE);
        if (expectedState == null
                || binding == null
                || !MessageDigest.isEqual(
                        expectedState.getBytes(StandardCharsets.UTF_8),
                        body.state().getBytes(StandardCharsets.UTF_8))) {
            throw new CrmException(ErrorCode.CONFLICT, "Start connecting Facebook again");
        }
        try {
            metaPageService.complete(body.code(), binding);
        } catch (MetaException e) {
            LOG.warn("Meta connection failed (code {})", e.code());
            throw new CrmException(ErrorCode.CONFLICT, "Facebook did not accept the connection; try again");
        }
        return metaPageService.status();
    }

    /** Chooses the platform source whose pool gets the Page's leads, or none. */
    @PutMapping("/pages/{id}")
    MetaConnectionResponse linkMetaPage(@PathVariable UUID id, @Valid @RequestBody LinkMetaPageRequest body) {
        return metaPageService.link(id, body);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disconnectMeta() {
        metaPageService.disconnect();
    }
}
