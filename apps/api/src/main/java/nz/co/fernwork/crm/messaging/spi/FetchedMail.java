package nz.co.fernwork.crm.messaging.spi;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * One message read from the business mailbox, parsed (docs/adr/0018). Addresses are lowercase. The text is the
 * plain part, or the HTML part as text; it is personal information and never logged.
 *
 * @param uid the message's UID in its folder
 * @param headersOnly the message was too large, so only its headers were read
 * @param attachmentNames names of the files that were not read: over the count or size limits, or a mail inside
 *     the mail
 * @param bounce for a delivery report: the Message-IDs of the mail that could not be delivered
 * @param html the raw HTML part, not cleaned yet (docs/adr/0019)
 * @param files the file parts that were read, attachments and inline pictures
 */
public record FetchedMail(
        long uid,
        boolean headersOnly,
        Optional<String> fromEmail,
        Optional<String> fromName,
        Optional<String> replyTo,
        List<String> to,
        List<String> cc,
        Optional<String> subject,
        String text,
        List<String> attachmentNames,
        Optional<String> messageId,
        Optional<Instant> date,
        String inReplyTo,
        String references,
        boolean spam,
        boolean automatic,
        boolean bulk,
        Optional<List<String>> bounce,
        Optional<String> html,
        List<MailFile> files) {}
