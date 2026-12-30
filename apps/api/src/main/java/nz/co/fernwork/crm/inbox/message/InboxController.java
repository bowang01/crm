package nz.co.fernwork.crm.inbox.message;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.inbox.message.InboxThreadService.AttachmentContent;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse.MessageHtmlResponse;
import nz.co.fernwork.crm.inbox.message.dto.ConversationSummaryResponse;
import nz.co.fernwork.crm.inbox.message.dto.InboxSummaryResponse;
import nz.co.fernwork.crm.inbox.message.dto.LinkConversationRequest;
import nz.co.fernwork.crm.inbox.message.dto.RecordConversationResponse;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.shared.web.FileResponses;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The inbox as conversations. Assigned to me is every member's; the shared mailbox needs the role switch "use the
 * inbox" (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md).
 */
@RestController
@RequestMapping("/api/v1/inbox")
class InboxController {

    private final InboxThreadService inboxThreadService;
    private final RecordConversationService recordConversationService;

    InboxController(InboxThreadService inboxThreadService, RecordConversationService recordConversationService) {
        this.inboxThreadService = inboxThreadService;
        this.recordConversationService = recordConversationService;
    }

    /**
     * The conversations of one customer (those on no lead or project), lead or project, with the activities filed
     * from them; give exactly one id. Whoever may open the record may list them, without the inbox switch.
     */
    @GetMapping("/record-conversations")
    PageResponse<RecordConversationResponse> listRecordConversations(
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return recordConversationService.list(
                new Subject(customerId, leadId, projectId), new PageParams(page, pageSize));
    }

    @GetMapping("/conversations")
    PageResponse<ConversationSummaryResponse> listConversations(
            @RequestParam(defaultValue = "ASSIGNED") InboxList list,
            @RequestParam(defaultValue = "ALL") InboxFilter filter,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return inboxThreadService.list(list, filter, new PageParams(page, pageSize));
    }

    /** How many received messages wait unopened, for the menu. */
    @GetMapping("/summary")
    InboxSummaryResponse getInboxSummary() {
        return inboxThreadService.summary();
    }

    @GetMapping("/conversations/{id}")
    ConversationResponse getConversation(@PathVariable UUID id) {
        return inboxThreadService.get(id);
    }

    @PostMapping("/conversations/{id}/read")
    ConversationResponse markConversationRead(@PathVariable UUID id) {
        return inboxThreadService.markRead(id);
    }

    /** Links the conversation to one customer, lead or project; its mail becomes EMAIL activities there. */
    @PostMapping("/conversations/{id}/link")
    ConversationResponse linkConversation(@PathVariable UUID id, @Valid @RequestBody LinkConversationRequest body) {
        return inboxThreadService.link(id, body);
    }

    /** The whole mail as cleaned HTML, for a frame without scripts (docs/adr/0019). */
    @GetMapping("/conversations/{id}/messages/{messageId}/html")
    MessageHtmlResponse getMessageHtml(@PathVariable UUID id, @PathVariable UUID messageId) {
        return inboxThreadService.html(id, messageId);
    }

    /** A file of a received mail: a download, or with inline=true a picture or PDF shown in the browser. */
    @GetMapping("/attachments/{id}/content")
    ResponseEntity<InputStreamResource> downloadInboxAttachment(
            @PathVariable UUID id, @RequestParam(defaultValue = "false") boolean inline) {
        AttachmentContent content = inboxThreadService.attachment(id);
        return FileResponses.file(
                content.fileName(), content.contentType(), content.sizeBytes(), content.stream(), inline);
    }

    @DeleteMapping("/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteConversation(@PathVariable UUID id) {
        inboxThreadService.delete(id);
    }
}
