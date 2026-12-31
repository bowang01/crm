package nz.co.fernwork.crm.messaging.message;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.message.dto.MessageContextResponse;
import nz.co.fernwork.crm.messaging.message.dto.SendEmailRequest;
import nz.co.fernwork.crm.messaging.message.dto.SendSmsRequest;
import nz.co.fernwork.crm.messaging.message.dto.SentMessageResponse;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Emails and SMS sent from customers, leads and projects the member may open. */
@RestController
@RequestMapping("/api/v1/messages")
class SentMessageController {

    private final SentMessageService sentMessageService;

    SentMessageController(SentMessageService sentMessageService) {
        this.sentMessageService = sentMessageService;
    }

    /** The messages of one customer (those on no lead or project), lead or project; give exactly one id. */
    @GetMapping
    PageResponse<SentMessageResponse> listSentMessages(
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return sentMessageService.list(new Subject(customerId, leadId, projectId), new PageParams(page, pageSize));
    }

    /** The email and phone a message from this record goes to by default. */
    @GetMapping("/context")
    MessageContextResponse getMessageContext(
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId) {
        return sentMessageService.context(new Subject(customerId, leadId, projectId));
    }

    @PostMapping("/email")
    @ResponseStatus(HttpStatus.CREATED)
    SentMessageResponse sendEmail(@Valid @RequestBody SendEmailRequest body) {
        return sentMessageService.sendEmail(body);
    }

    @PostMapping("/sms")
    @ResponseStatus(HttpStatus.CREATED)
    SentMessageResponse sendSms(@Valid @RequestBody SendSmsRequest body) {
        return sentMessageService.sendSms(body);
    }
}
