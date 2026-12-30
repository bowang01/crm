package nz.co.fernwork.crm.messaging.mailbox.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import nz.co.fernwork.crm.messaging.mailbox.MailSecurity;
import nz.co.fernwork.crm.messaging.mailbox.MailboxPreset;

/**
 * Connects the business mailbox, or replaces its servers or app password (docs/adr/0018). GMAIL needs only the
 * address and the app password; OTHER also needs both servers. The password is never sent back.
 */
public record ConnectMailboxRequest(
        @Schema(requiredMode = REQUIRED) @NotNull MailboxPreset preset,

        @Schema(requiredMode = REQUIRED) @NotBlank @Email @Size(max = 256)
        String emailAddress,

        @Schema(description = "Sign-in name when it is not the address")
        Optional<@Size(max = 256) String> username,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
        String password,

        Optional<@Size(max = 255) String> imapHost,
        Optional<@Min(1) @Max(65535) Integer> imapPort,
        Optional<MailSecurity> imapSecurity,
        Optional<@Size(max = 255) String> smtpHost,
        Optional<@Min(1) @Max(65535) Integer> smtpPort,
        Optional<MailSecurity> smtpSecurity) {

    /** Never shows the password, in case the request ends up in a log. */
    @Override
    public String toString() {
        return "ConnectMailboxRequest[preset=" + preset + ", imapHost=" + imapHost + ", smtpHost=" + smtpHost + "]";
    }
}
