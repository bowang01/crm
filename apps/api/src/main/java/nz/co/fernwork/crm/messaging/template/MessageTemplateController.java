package nz.co.fernwork.crm.messaging.template;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.template.dto.CreateMessageTemplateRequest;
import nz.co.fernwork.crm.messaging.template.dto.FilledTemplateResponse;
import nz.co.fernwork.crm.messaging.template.dto.MessageTemplateResponse;
import nz.co.fernwork.crm.messaging.template.dto.UpdateMessageTemplateRequest;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Every member reads the templates; changes need the role switch "settings". */
@RestController
@RequestMapping("/api/v1/message-templates")
class MessageTemplateController {

    private final MessageTemplateService messageTemplateService;

    MessageTemplateController(MessageTemplateService messageTemplateService) {
        this.messageTemplateService = messageTemplateService;
    }

    @GetMapping
    PageResponse<MessageTemplateResponse> listMessageTemplates(
            @RequestParam Optional<MessageChannel> channel,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return messageTemplateService.list(channel, new PageParams(page, pageSize));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    MessageTemplateResponse createMessageTemplate(@Valid @RequestBody CreateMessageTemplateRequest body) {
        return messageTemplateService.create(body);
    }

    @PutMapping("/{id}")
    MessageTemplateResponse updateMessageTemplate(
            @PathVariable UUID id, @Valid @RequestBody UpdateMessageTemplateRequest body) {
        return messageTemplateService.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteMessageTemplate(@PathVariable UUID id) {
        messageTemplateService.delete(id);
    }

    /** The template filled in for one customer, lead or project (give exactly one id). */
    @GetMapping("/{id}/filled")
    FilledTemplateResponse fillMessageTemplate(
            @PathVariable UUID id,
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId) {
        return messageTemplateService.fill(id, new Subject(customerId, leadId, projectId));
    }
}
