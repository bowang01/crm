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
import nz.co.fernwork.crm.activities.spi.MessageActivityService;
import nz.co.fernwork.crm.inbox.message.InboundAddressLookup.SentMessageTarget;
import nz.co.fernwork.crm.inbox.message.InboundAddressLookup.SourceTarget;
import nz.co.fernwork.crm.inbox.message.InboxMessage.Received;
import nz.co.fernwork.crm.pool.spi.PoolMailIntakeService;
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

    private final InboundAddressLookup inboundAddressLookup;
    private final TenantWorkService tenantWorkService;
    private final InboxMessageRepository inboxMessageRepository;
    private final MessageActivityService messageActivityService;
    private final PoolMailIntakeService poolMailIntakeService;
    private final InboundRateLimiter inboundRateLimiter;
    private final JdbcClient jdbcClient;
    private final Clock clock;
    private final String secret;
    private final String inboundDomain;

    InboundMailService(
            InboundAddressLookup inboundAddressLookup,
            TenantWorkService tenantWorkService,
            InboxMessageRepository inboxMessageRepository,
            MessageActivityService messageActivityService,
            PoolMailIntakeService poolMailIntakeService,
            InboundRateLimiter inboundRateLimiter,
            JdbcClient jdbcClient,
            Clock clock,
            @Value("${crm.messaging.postmark.inbound-secret:}") String secret,
            @Value("${crm.messaging.inbound-domain:}") String inboundDomain) {
        this.inboundAddressLookup = inboundAddressLookup;
        this.tenantWorkService = tenantWorkService;
        this.inboxMessageRepository = inboxMessageRepository;
        this.messageActivityService = messageActivityService;
        this.poolMailIntakeService = poolMailIntakeService;
        this.inboundRateLimiter = inboundRateLimiter;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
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

    private void store(UUID tenantId, JsonNode mail, Optional<SentMessageTarget> reply) {
        inboundRateLimiter.hit(tenantId);
        Received received = received(mail);
        tenantWorkService.inTenant(tenantId, () -> {
            if (alreadySeen(tenantId, received.internetMessageId())) {
                return null;
            }
            InboxMessage message = InboxMessage.receive(received, reply.map(SentMessageTarget::sentMessageId));
            // Only the person the message was sent to may answer into its record: the token is in the Reply-To address
            // and travels with a forwarded mail. The customer is locked first, like every row added to a record; a
            // deleted customer, lead or project leaves the mail unfiled in the inbox.
            if (reply.isPresent()
                    && reply.get().toAddress().equalsIgnoreCase(received.fromEmail())
                    && lockCustomer(tenantId, reply.get().customerId())
                    && recordsExist(tenantId, reply.get())) {
                SentMessageTarget target = reply.get();
                UUID activityId = messageActivityService.recordReply(
                        target.customerId(),
                        target.leadId(),
                        target.projectId(),
                        target.ownerId(),
                        target.teamId(),
                        activityText(received),
                        received.receivedAt());
                message.fileAsReply(
                        target.customerId(), target.leadId(), target.projectId(), activityId, clock.instant());
            }
            inboxMessageRepository.save(message);
            inboxMessageRepository.flush();
            return null;
        });
    }

    /** Mail to the address of a platform source becomes a pool enquiry; without a usable sender it waits in the inbox. */
    private void intake(SourceTarget source, JsonNode mail) {
        inboundRateLimiter.hit(source.tenantId());
        Received received = received(mail);
        String name = received.fromName().filter(text -> !text.isBlank()).orElse(null);
        String replyTo = mail.path("ReplyTo").asString("").strip();
        String address = replyTo.contains("@") && !replyTo.contains(",") && !replyTo.contains(" ")
                ? replyTo
                : received.fromEmail();
        tenantWorkService.inTenant(source.tenantId(), () -> {
            if (alreadySeen(source.tenantId(), received.internetMessageId())) {
                return null;
            }
            if (name == null) {
                inboxMessageRepository.save(InboxMessage.receive(received, Optional.empty()));
                inboxMessageRepository.flush();
                return null;
            }
            boolean taken = poolMailIntakeService.accept(
                    source.sourceId(),
                    name.length() > 200 ? name.substring(0, 200) : name,
                    address.length() > 256 ? address.substring(0, 256) : address,
                    received.subject().orElse(null),
                    received.body());
            if (!taken) {
                LOG.warn("Mail for a platform source was not taken into the pool: the source is gone");
                return null;
            }
            // A deleted row with no personal data remembers the Message-ID, so a repeated delivery makes no second
            // enquiry
            InboxMessage marker = InboxMessage.receive(
                    new Received(
                            "pool",
                            Optional.empty(),
                            Optional.empty(),
                            "",
                            List.of(),
                            received.internetMessageId(),
                            received.receivedAt()),
                    Optional.empty());
            marker.delete(clock.instant());
            inboxMessageRepository.save(marker);
            inboxMessageRepository.flush();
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

    /** The lead and the project of the message answered are still there. */
    private boolean recordsExist(UUID tenantId, SentMessageTarget target) {
        boolean lead = target.leadId().map(id -> exists("leads", tenantId, id)).orElse(true);
        boolean project =
                target.projectId().map(id -> exists("projects", tenantId, id)).orElse(true);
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
            text = stripTags(mail.path("HtmlBody").asString(""));
        }
        text = text.strip();
        if (text.length() > MAX_BODY) {
            text = text.substring(0, MAX_BODY);
        }
        List<String> attachments = new ArrayList<>();
        for (JsonNode attachment : mail.path("Attachments")) {
            String name = attachment.path("Name").asString("");
            if (!name.isBlank() && attachments.size() < 20) {
                attachments.add(name.length() > 200 ? name.substring(0, 200) : name);
            }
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
                receivedAt(mail));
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

    /** Tags and entities out of an HTML-only mail; the result is shown as plain text, never as HTML. */
    private static String stripTags(String html) {
        return html.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ")
                .replaceAll("(?i)<br\\s*/?>|</p>|</div>|</li>", "\n")
                .replaceAll("<[^>]*>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n\\s*\\n+", "\n\n");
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
