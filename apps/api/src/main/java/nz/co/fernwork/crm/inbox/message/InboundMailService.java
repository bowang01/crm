package nz.co.fernwork.crm.inbox.message;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import nz.co.fernwork.crm.activities.spi.MessageActivityService;
import nz.co.fernwork.crm.inbox.live.InboxEventPublisher;
import nz.co.fernwork.crm.inbox.message.InboundAddressLookup.SentMessageTarget;
import nz.co.fernwork.crm.inbox.message.InboundAddressLookup.SourceTarget;
import nz.co.fernwork.crm.inbox.message.InboxMessage.Received;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService.Link;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService.Summary;
import nz.co.fernwork.crm.messaging.spi.MailFile;
import nz.co.fernwork.crm.pool.spi.PoolMailIntakeService;
import nz.co.fernwork.crm.shared.mail.EmailHtml;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.TenantWorkService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Takes the mail that the provider posts to the inbound webhook (docs/adr/0007-email-sms-and-inbox.md). There is
 * no session: the request proves itself with the password of the Basic authentication in the webhook address,
 * and the recipient address decides the business and what happens to the mail. Mail that is not wanted (spam,
 * automatic, no sender, a repeat, an unknown address) is dropped and answered as accepted, so the provider does
 * not send it again. Nothing about the mail is logged.
 */
@Service
public class InboundMailService {

    private static final Logger LOG = LoggerFactory.getLogger(InboundMailService.class);
    private static final int MAX_BODY = 50_000;
    private static final String REPLY_PREFIX = "reply+";
    private static final int STORE_ATTEMPTS = 3;

    /** The conversation was linked or unlinked while the mail was being stored. */
    private static final class LinkChangedException extends RuntimeException {
        LinkChangedException() {
            super(null, null, false, false);
        }
    }

    private final InboundAddressLookup inboundAddressLookup;
    private final TenantWorkService tenantWorkService;
    private final InboxMessageRepository inboxMessageRepository;
    private final MessageActivityService messageActivityService;
    private final PoolMailIntakeService poolMailIntakeService;
    private final InboxConversationService inboxConversationService;
    private final InboundRateLimiter inboundRateLimiter;
    private final JdbcClient jdbcClient;
    private final Clock clock;
    private final InboxEventPublisher inboxEventPublisher;
    private final ReceivedFiles receivedFiles;
    private final String secret;
    private final String inboundDomain;

    InboundMailService(
            InboundAddressLookup inboundAddressLookup,
            TenantWorkService tenantWorkService,
            InboxMessageRepository inboxMessageRepository,
            MessageActivityService messageActivityService,
            PoolMailIntakeService poolMailIntakeService,
            InboxConversationService inboxConversationService,
            InboundRateLimiter inboundRateLimiter,
            JdbcClient jdbcClient,
            Clock clock,
            InboxEventPublisher inboxEventPublisher,
            ReceivedFiles receivedFiles,
            @Value("${crm.messaging.postmark.inbound-secret:}") String secret,
            @Value("${crm.messaging.inbound-domain:}") String inboundDomain) {
        this.inboundAddressLookup = inboundAddressLookup;
        this.tenantWorkService = tenantWorkService;
        this.inboxMessageRepository = inboxMessageRepository;
        this.messageActivityService = messageActivityService;
        this.poolMailIntakeService = poolMailIntakeService;
        this.inboxConversationService = inboxConversationService;
        this.inboundRateLimiter = inboundRateLimiter;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
        this.inboxEventPublisher = inboxEventPublisher;
        this.receivedFiles = receivedFiles;
        this.secret = secret;
        this.inboundDomain = inboundDomain;
    }

    /** FORBIDDEN unless the Authorization header carries the secret; otherwise the mail is handled or dropped. */
    public void accept(String authorization, JsonNode mail) {
        if (!passwordMatches(authorization)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Optional<String> recipient = recipient(mail);
        if (recipient.isEmpty() || !unwanted(mail).isEmpty()) {
            return;
        }
        String local = recipient.get().substring(0, recipient.get().indexOf('@'));
        if (local.startsWith(REPLY_PREFIX)) {
            inboundAddressLookup
                    .byReplyToken(local.substring(REPLY_PREFIX.length()))
                    .ifPresent(target -> store(target.tenantId(), mail, Optional.of(target)));
            return;
        }
        String key = local.contains("+") ? local.substring(0, local.indexOf('+')) : local;
        Optional<UUID> inbox = inboundAddressLookup.tenantByInboxKey(key);
        if (inbox.isPresent()) {
            store(inbox.get(), mail, Optional.empty());
            return;
        }
        inboundAddressLookup.sourceByMailKey(key).ifPresent(source -> intake(source, mail));
    }

    /** The reasons to drop a mail; empty for a wanted one. */
    private List<String> unwanted(JsonNode mail) {
        List<String> reasons = new ArrayList<>();
        if (email(mail).isEmpty()) {
            reasons.add("no sender");
        }
        for (JsonNode header : mail.path("Headers")) {
            String name = header.path("Name").asString("").toLowerCase(Locale.ROOT);
            String value =
                    header.path("Value").asString("").toLowerCase(Locale.ROOT).strip();
            if (name.equals("x-spam-status") && value.startsWith("yes")) {
                reasons.add("spam");
            }
            if (name.equals("auto-submitted") && !value.equals("no")) {
                reasons.add("automatic");
            }
            if (name.equals("precedence") && (value.equals("bulk") || value.equals("junk"))) {
                reasons.add("bulk");
            }
        }
        return reasons;
    }

    /**
     * Stores received mail in its conversation (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md): the
     * one of the sent message it answers, else the one holding a message it names, always with the same outside
     * address, else a new one. Mail that joins a linked conversation is filed on its record at once, as an activity
     * of the conversation's owner (or of whoever sent the answered message), who is told about it.
     */
    private void store(UUID tenantId, JsonNode mail, Optional<SentMessageTarget> reply) {
        inboundRateLimiter.hit(tenantId);
        Received received = received(mail);
        storeWithRetry(
                tenantId,
                received,
                receivedFiles.check(received.files()),
                reply,
                conversationId ->
                        InboxMessage.receive(received, reply.map(SentMessageTarget::sentMessageId), conversationId));
    }

    /**
     * Mail read from the business mailbox's INBOX (docs/adr/0018), stored like mail through the webhook: in its
     * conversation, filed on the linked record. A message read before (same Message-ID) is left alone.
     */
    void storeFromMailbox(UUID tenantId, Received received, long uidValidity, long uid) {
        storeWithRetry(
                tenantId,
                received,
                receivedFiles.check(received.files()),
                Optional.empty(),
                conversationId -> InboxMessage.receiveFromMailbox(received, conversationId, uidValidity, uid));
    }

    /**
     * Mail written in the business mailbox itself, read from its Sent folder (docs/adr/0018): shown in the
     * conversation with that address, or a new one, on the business side. It is not filed as an activity and
     * nobody is told about it.
     */
    void storeWrittenInMailbox(UUID tenantId, Received written, String toEmail, long uidValidity, long uid) {
        ReceivedFiles.Checked files = receivedFiles.check(written.files());
        tenantWorkService.inTenant(tenantId, () -> {
            if (alreadySeen(tenantId, written.internetMessageId())) {
                return null;
            }
            Optional<UUID> found = inboxConversationService.findForReceived(
                    toEmail, Optional.empty(), MailHeaders.named(written.inReplyTo(), written.referenceIds()));
            // A linked conversation is locked after its customer, like every row added to a record
            found.flatMap(inboxConversationService::find)
                    .flatMap(Summary::link)
                    .ifPresent(linked -> lockCustomer(tenantId, linked.customerId()));
            UUID conversationId = inboxConversationService.received(
                    found, toEmail, Optional.empty(), written.subject(), written.receivedAt());
            InboxMessage message = InboxMessage.sentFromMailbox(written, toEmail, conversationId, uidValidity, uid);
            message.notKept(files.refused());
            InboxMessage saved = inboxMessageRepository.save(message);
            inboxMessageRepository.flush();
            receivedFiles.store(tenantId, saved.getId(), files.kept());
            inboxEventPublisher.changed(
                    tenantId,
                    found.flatMap(inboxConversationService::find)
                            .flatMap(Summary::link)
                            .flatMap(Link::ownerId));
            return null;
        });
    }

    private void storeWithRetry(
            UUID tenantId,
            Received received,
            ReceivedFiles.Checked files,
            Optional<SentMessageTarget> reply,
            Function<UUID, InboxMessage> message) {
        for (int attempt = 1; ; attempt++) {
            try {
                storeOnce(tenantId, received, files, reply, message);
                return;
            } catch (LinkChangedException e) {
                if (attempt == STORE_ATTEMPTS) {
                    throw new IllegalStateException("The conversation kept changing while mail was stored", e);
                }
            }
        }
    }

    /**
     * One try at storing: the link is read before the customer is locked, then checked again once the conversation
     * is locked. A link made in between rolls this back (LinkChangedException) and the next try files the mail.
     */
    private void storeOnce(
            UUID tenantId,
            Received received,
            ReceivedFiles.Checked files,
            Optional<SentMessageTarget> reply,
            Function<UUID, InboxMessage> newMessage) {
        tenantWorkService.inTenant(tenantId, () -> {
            if (alreadySeen(tenantId, received.internetMessageId())) {
                return null;
            }
            Optional<UUID> found = inboxConversationService.findForReceived(
                    received.fromEmail(),
                    reply.map(SentMessageTarget::sentMessageId),
                    MailHeaders.named(received.inReplyTo(), received.referenceIds()));
            Optional<Link> link = found.flatMap(inboxConversationService::find).flatMap(Summary::link);
            // The customer is locked before the conversation, like every row added to a record; a deleted customer,
            // lead or project leaves the mail unfiled in its conversation
            Optional<UUID> filedBy = link.flatMap(linked -> linked.ownerId()
                    .or(() -> reply.map(SentMessageTarget::ownerId))
                    .filter(owner -> lockCustomer(tenantId, linked.customerId()) && recordsExist(tenantId, linked)));
            UUID conversationId = inboxConversationService.received(
                    found, received.fromEmail(), received.fromName(), received.subject(), received.receivedAt());
            if (!inboxConversationService
                    .find(conversationId)
                    .flatMap(Summary::link)
                    .equals(link)) {
                throw new LinkChangedException();
            }
            InboxMessage message = newMessage.apply(conversationId);
            message.notKept(files.refused());
            if (filedBy.isPresent()) {
                Link linked = link.get();
                UUID activityId = messageActivityService.recordReply(
                        linked.customerId(),
                        linked.leadId(),
                        linked.projectId(),
                        filedBy.get(),
                        linked.ownerId().isPresent() ? linked.teamId() : reply.flatMap(SentMessageTarget::teamId),
                        activityText(received),
                        received.receivedAt());
                message.fileAsReply(
                        linked.customerId(), linked.leadId(), linked.projectId(), activityId, clock.instant());
            }
            InboxMessage saved = inboxMessageRepository.save(message);
            inboxMessageRepository.flush();
            receivedFiles.store(tenantId, saved.getId(), files.kept());
            inboxEventPublisher.messageArrived(tenantId, conversationId, link.flatMap(Link::ownerId));
            return null;
        });
    }

    /**
     * Mail to the address of a platform source is kept in a new conversation of the shared inbox and becomes a pool
     * enquiry linked to it (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). Without a sender's name, or
     * when the source is gone, it only waits in the inbox. A repeated delivery was dropped before (Message-ID), so
     * one mail gives one enquiry.
     */
    private void intake(SourceTarget source, JsonNode mail) {
        inboundRateLimiter.hit(source.tenantId());
        Received received = received(mail);
        ReceivedFiles.Checked files = receivedFiles.check(received.files());
        String name = received.fromName().filter(text -> !text.isBlank()).orElse(null);
        String replyTo = mail.path("ReplyTo").asString("").strip();
        String address = replyTo.contains("@") && !replyTo.contains(",") && !replyTo.contains(" ")
                ? replyTo
                : received.fromEmail();
        tenantWorkService.inTenant(source.tenantId(), () -> {
            if (alreadySeen(source.tenantId(), received.internetMessageId())) {
                return null;
            }
            // A platform often sends from its own address with the customer in Reply-To: answers go to the customer
            UUID conversationId = inboxConversationService.received(
                    Optional.empty(),
                    address.length() > 256 ? address.substring(0, 256) : address,
                    received.fromName(),
                    received.subject(),
                    received.receivedAt());
            InboxMessage message = InboxMessage.receive(received, Optional.empty(), conversationId);
            message.notKept(files.refused());
            InboxMessage saved = inboxMessageRepository.save(message);
            inboxMessageRepository.flush();
            receivedFiles.store(source.tenantId(), saved.getId(), files.kept());
            inboxEventPublisher.messageArrived(source.tenantId(), conversationId, Optional.empty());
            if (name == null) {
                return null;
            }
            boolean taken = poolMailIntakeService.accept(
                    source.sourceId(),
                    name.length() > 200 ? name.substring(0, 200) : name,
                    address.length() > 256 ? address.substring(0, 256) : address,
                    received.subject().orElse(null),
                    received.body(),
                    conversationId);
            if (!taken) {
                LOG.warn("Mail for a platform source stays in the inbox only: the source is gone");
            }
            return null;
        });
    }

    /** Whether this Message-ID came before, also when its mail was deleted or became an enquiry. */
    private boolean alreadySeen(UUID tenantId, String internetMessageId) {
        return !jdbcClient
                .sql("select 1 from inbox_messages where tenant_id = ? and internet_message_id = ?")
                .params(tenantId, internetMessageId)
                .query(Integer.class)
                .list()
                .isEmpty();
    }

    /** The lead and the project of the conversation's record are still there. */
    private boolean recordsExist(UUID tenantId, Link link) {
        boolean lead = link.leadId().map(id -> exists("leads", tenantId, id)).orElse(true);
        boolean project =
                link.projectId().map(id -> exists("projects", tenantId, id)).orElse(true);
        return lead && project;
    }

    private boolean exists(String table, UUID tenantId, UUID id) {
        return !jdbcClient
                .sql("select 1 from " + table + " where tenant_id = ? and id = ? and deleted_at is null")
                .params(tenantId, id)
                .query(Integer.class)
                .list()
                .isEmpty();
    }

    private Received received(JsonNode mail) {
        String text = mail.path("TextBody").asString("");
        if (text.isBlank()) {
            text = EmailHtml.toText(mail.path("HtmlBody").asString(""));
        }
        text = text.strip();
        if (text.length() > MAX_BODY) {
            text = text.substring(0, MAX_BODY);
        }
        List<String> attachments = new ArrayList<>();
        List<MailFile> files = new ArrayList<>();
        for (JsonNode attachment : mail.path("Attachments")) {
            String name = attachment.path("Name").asString("").strip();
            if (name.isBlank() || attachments.size() + files.size() >= ReceivedFiles.MAX_FILES) {
                continue;
            }
            name = name.length() > 200 ? name.substring(0, 200) : name;
            Optional<byte[]> content = decoded(attachment.path("Content").asString(""));
            if (content.isEmpty()) {
                attachments.add(name);
                continue;
            }
            // Postmark gives the Content-ID without angle brackets; a picture with one is shown inside the HTML
            Optional<String> contentId = Optional.of(
                            attachment.path("ContentID").asString("").strip())
                    .map(id -> id.startsWith("cid:") ? id.substring(4) : id)
                    .filter(id -> !id.isEmpty() && id.length() <= 300);
            boolean inline = contentId.isPresent()
                    && attachment
                            .path("ContentType")
                            .asString("")
                            .toLowerCase(Locale.ROOT)
                            .startsWith("image/");
            files.add(new MailFile(name, contentId, inline, content.get()));
        }
        String subject = mail.path("Subject").asString("").strip();
        return new Received(
                email(mail).orElseThrow(),
                Optional.of(mail.path("FromName").asString("").strip())
                        .filter(name -> !name.isEmpty())
                        .map(name -> name.length() > 200 ? name.substring(0, 200) : name),
                Optional.of(subject)
                        .filter(value -> !value.isEmpty())
                        .map(value -> value.length() > 500 ? value.substring(0, 500) : value),
                text,
                attachments,
                messageId(mail),
                receivedAt(mail),
                MailHeaders.inReplyTo(header(mail, "In-Reply-To")),
                MailHeaders.references(header(mail, "References")),
                EmailHtml.cleanReceived(mail.path("HtmlBody").asString("")),
                List.copyOf(files));
    }

    /** The bytes of a base64 attachment; empty when it is missing or broken. */
    private static Optional<byte[]> decoded(String base64) {
        if (base64.isBlank()) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Base64.getMimeDecoder().decode(base64);
            return bytes.length == 0 ? Optional.empty() : Optional.of(bytes);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** The value of a header, empty when the mail does not have it. */
    private static String header(JsonNode mail, String name) {
        for (JsonNode header : mail.path("Headers")) {
            if (header.path("Name").asString("").equalsIgnoreCase(name)) {
                return header.path("Value").asString("");
            }
        }
        return "";
    }

    private Optional<String> email(JsonNode mail) {
        String from = mail.path("FromFull")
                .path("Email")
                .asString(mail.path("From").asString(""))
                .strip();
        return from.contains("@") && from.length() <= 256 ? Optional.of(from) : Optional.empty();
    }

    /** The address the mail was sent to, lowercase, in the inbound domain when one is set. */
    private Optional<String> recipient(JsonNode mail) {
        String original = mail.path("OriginalRecipient").asString("");
        if (original.isBlank()) {
            original = mail.path("ToFull").path(0).path("Email").asString("");
        }
        String address = original.strip().toLowerCase(Locale.ROOT);
        int at = address.indexOf('@');
        if (at <= 0) {
            return Optional.empty();
        }
        // Without a configured inbound domain no mail is taken, like without the secret
        if (inboundDomain.isBlank() || !address.substring(at + 1).equals(inboundDomain.toLowerCase(Locale.ROOT))) {
            return Optional.empty();
        }
        return Optional.of(address);
    }

    private static String messageId(JsonNode mail) {
        for (JsonNode header : mail.path("Headers")) {
            if (header.path("Name").asString("").equalsIgnoreCase("Message-ID")) {
                String value = header.path("Value").asString("").strip();
                if (!value.isEmpty()) {
                    return value.length() > 300 ? value.substring(0, 300) : value;
                }
            }
        }
        String provider = mail.path("MessageID").asString("");
        return provider.isBlank() ? UUID.randomUUID().toString() : provider;
    }

    private Instant receivedAt(JsonNode mail) {
        String date = mail.path("Date").asString("");
        try {
            return ZonedDateTime.parse(date, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant();
        } catch (DateTimeParseException e) {
            try {
                return OffsetDateTime.parse(date).toInstant();
            } catch (DateTimeParseException ignored) {
                return clock.instant();
            }
        }
    }

    private static String activityText(Received received) {
        String text = received.subject().orElse("") + "\n\n" + received.body();
        return text.strip().length() > 10000 ? text.strip().substring(0, 10000) : text.strip();
    }

    /** Locks the customer row first; false when it is gone. */
    private boolean lockCustomer(UUID tenantId, UUID customerId) {
        return !jdbcClient
                .sql("select id from customers where tenant_id = ? and id = ? and deleted_at is null for update")
                .params(tenantId, customerId)
                .query(UUID.class)
                .list()
                .isEmpty();
    }

    private boolean passwordMatches(String authorization) {
        if (secret.isBlank() || authorization == null || !authorization.startsWith("Basic ")) {
            return false;
        }
        String decoded;
        try {
            decoded = new String(
                    Base64.getDecoder().decode(authorization.substring(6).strip()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String password = decoded.substring(decoded.indexOf(':') + 1);
        return MessageDigest.isEqual(
                password.getBytes(StandardCharsets.UTF_8), secret.getBytes(StandardCharsets.UTF_8));
    }
}
