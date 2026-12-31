package nz.co.fernwork.crm.inbox.live;

import jakarta.servlet.http.HttpServletResponse;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The live inbox (docs/adr/0018): a Server-Sent Events stream of what changed. Every member has their assigned
 * conversations; members whose role uses the inbox also hear about the shared ones.
 */
@RestController
@RequestMapping("/api/v1/inbox/events")
class InboxEventController {

    private final InboxEventHub hub;
    private final CurrentUser currentUser;

    InboxEventController(InboxEventHub hub, CurrentUser currentUser) {
        this.hub = hub;
        this.currentUser = currentUser;
    }

    /**
     * Events of the current business: {"type":"MESSAGE","conversationId":…} when mail arrives and {"type":"CHANGED"}
     * when conversations are read, linked or deleted. Reload through the inbox endpoints on each. Closes after 30
     * minutes; open it again.
     */
    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter streamInboxEvents(HttpServletResponse response) {
        CurrentMember member = currentUser.requireMember();
        // nginx passes the events at once instead of collecting them
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
        return hub.open(member.tenantId(), member.userId(), member.may(Permission.USE_INBOX));
    }
}
