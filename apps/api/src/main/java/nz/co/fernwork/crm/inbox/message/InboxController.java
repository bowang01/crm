package nz.co.fernwork.crm.inbox.message;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import nz.co.fernwork.crm.inbox.message.dto.InboxMessageResponse;
import nz.co.fernwork.crm.inbox.message.dto.InboxSummaryResponse;
import nz.co.fernwork.crm.inbox.message.dto.SaveInboxMessageRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The inbox: needs the role switch "use the inbox". */
@RestController
@RequestMapping("/api/v1/inbox")
class InboxController {

    private final InboxMessageService inboxMessageService;

    InboxController(InboxMessageService inboxMessageService) {
        this.inboxMessageService = inboxMessageService;
    }

    @GetMapping
    PageResponse<InboxMessageResponse> listInboxMessages(
            @RequestParam(defaultValue = "ALL") InboxFilter filter,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return inboxMessageService.list(filter, new PageParams(page, pageSize));
    }

    /** How many messages nobody has opened yet, for the menu. */
    @GetMapping("/summary")
    InboxSummaryResponse getInboxSummary() {
        return inboxMessageService.summary();
    }

    @GetMapping("/{id}")
    InboxMessageResponse getInboxMessage(@PathVariable UUID id) {
        return inboxMessageService.get(id);
    }

    @PostMapping("/{id}/read")
    InboxMessageResponse markInboxMessageRead(@PathVariable UUID id) {
        return inboxMessageService.markRead(id);
    }

    /** Saves the message to one customer, lead or project as an EMAIL activity. */
    @PostMapping("/{id}/save")
    InboxMessageResponse saveInboxMessage(@PathVariable UUID id, @Valid @RequestBody SaveInboxMessageRequest body) {
        return inboxMessageService.saveTo(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteInboxMessage(@PathVariable UUID id) {
        inboxMessageService.delete(id);
    }
}
