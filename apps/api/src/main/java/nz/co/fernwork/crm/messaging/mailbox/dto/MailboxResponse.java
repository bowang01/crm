package nz.co.fernwork.crm.messaging.mailbox.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import nz.co.fernwork.crm.messaging.mailbox.MailSecurity;
import nz.co.fernwork.crm.messaging.mailbox.MailboxPreset;
import nz.co.fernwork.crm.messaging.mailbox.MailboxStatus;

/** The business mailbox as the settings page and the inbox show it; never the password. */
public record MailboxResponse(
        @Schema(requiredMode = REQUIRED, description = "Whether passwords can be stored (the key is set)")
        boolean available,

        @Schema(requiredMode = REQUIRED) boolean connected,
        Optional<MailboxPreset> preset,
        Optional<String> emailAddress,
        Optional<String> username,
        Optional<String> imapHost,
        Optional<Integer> imapPort,
        Optional<MailSecurity> imapSecurity,
        Optional<String> smtpHost,
        Optional<Integer> smtpPort,
        Optional<MailSecurity> smtpSecurity,

        @Schema(description = "Whether a Sent folder was found, so mail written in the mailbox shows in the CRM")
        Optional<Boolean> sentFolderFound,

        Optional<MailboxStatus> status,
        Optional<Instant> lastSyncedAt,

        @Schema(description = "Short code of the last failure, e.g. AUTH_FAILED or TIMEOUT")
        Optional<String> lastError,

        Optional<Instant> connectedAt) {

    public static MailboxResponse none(boolean available) {
        return new MailboxResponse(
                available,
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }
}
