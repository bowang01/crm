package nz.co.fernwork.crm.messaging.mailbox;

import jakarta.validation.Valid;
import nz.co.fernwork.crm.messaging.mailbox.dto.ConnectMailboxRequest;
import nz.co.fernwork.crm.messaging.mailbox.dto.MailboxResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The business mailbox (docs/adr/0018). */
@RestController
@RequestMapping("/api/v1/inbox/mailbox")
class MailboxConnectionController {

    private final MailboxConnectionService mailboxConnectionService;

    MailboxConnectionController(MailboxConnectionService mailboxConnectionService) {
        this.mailboxConnectionService = mailboxConnectionService;
    }

    @GetMapping
    MailboxResponse getMailbox() {
        return mailboxConnectionService.status();
    }

    /** Connects or replaces the mailbox after a trial sign-in; MAILBOX_SIGN_IN_FAILED when the servers refuse. */
    @PutMapping
    MailboxResponse connectMailbox(@Valid @RequestBody ConnectMailboxRequest request) {
        return mailboxConnectionService.connect(request);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disconnectMailbox() {
        mailboxConnectionService.disconnect();
    }
}
