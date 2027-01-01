package nz.co.fernwork.crm.messaging.message;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.mailbox.MailboxSendService;
import nz.co.fernwork.crm.messaging.mailbox.MailboxSendService.MailboxAccount;
import nz.co.fernwork.crm.messaging.mailbox.MailboxSendService.Route;
import nz.co.fernwork.crm.messaging.message.SentMessage.Outgoing;
import nz.co.fernwork.crm.messaging.provider.SmsSender;
import nz.co.fernwork.crm.messaging.provider.SmsSender.OutgoingSms;
import nz.co.fernwork.crm.messaging.signature.SignatureService;
import nz.co.fernwork.crm.messaging.signature.SignatureService.SignatureForEmail;
import nz.co.fernwork.crm.messaging.spi.InvoiceAttachmentSource;
import nz.co.fernwork.crm.messaging.spi.InvoiceAttachmentSource.InvoiceFile;
import nz.co.fernwork.crm.messaging.template.MessageChannel;
import nz.co.fernwork.crm.sales.spi.QuoteDocumentService;
import nz.co.fernwork.crm.sales.spi.QuoteDocumentService.QuoteFile;
import nz.co.fernwork.crm.shared.mail.DeliveryException;
import nz.co.fernwork.crm.shared.mail.EmailSender;
import nz.co.fernwork.crm.shared.mail.EmailSender.Attachment;
import nz.co.fernwork.crm.shared.mail.EmailSender.InlinePart;
import nz.co.fernwork.crm.shared.mail.EmailSender.OutgoingEmail;
import nz.co.fernwork.crm.shared.mail.EmailSender.Threading;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.tenancy.spi.DemoTenantService;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.scheduling.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Hands one queued message to the email or SMS provider (docs/adr/0007-email-sms-and-inbox.md). The job
 * carries the tenant it works for. The provider is called outside any database transaction. A refused
 * address or number fails the message at once; provider or network trouble is tried again after a minute,
 * then after two, and fails the message after the third try. Logs hold only ids and codes, never the text.
 */
@Component
public class SendMessageJob {

    private static final Logger LOG = LoggerFactory.getLogger(SendMessageJob.class);

    /** Tries before a message fails for provider trouble. */
    static final int MAX_ATTEMPTS = 3;

    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final SentMessageRepository sentMessageRepository;
    private final QuoteDocumentService quoteDocumentService;
    private final InvoiceAttachmentSource invoiceAttachmentSource;
    private final EmailSender emailSender;
    private final MailboxSendService mailboxSendService;
    private final MessageAttachmentService messageAttachmentService;
    private final SignatureService signatureService;
    private final SmsSender smsSender;
    private final JdbcClient jdbcClient;
    private final Clock clock;
    private final DemoTenantService demoTenantService;
    private final String inboundDomain;

    SendMessageJob(
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            SentMessageRepository sentMessageRepository,
            QuoteDocumentService quoteDocumentService,
            InvoiceAttachmentSource invoiceAttachmentSource,
            EmailSender emailSender,
            MailboxSendService mailboxSendService,
            MessageAttachmentService messageAttachmentService,
            SignatureService signatureService,
            SmsSender smsSender,
            JdbcClient jdbcClient,
            Clock clock,
            DemoTenantService demoTenantService,
            @Value("${crm.messaging.inbound-domain:}") String inboundDomain) {
        this.demoTenantService = demoTenantService;
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.sentMessageRepository = sentMessageRepository;
        this.quoteDocumentService = quoteDocumentService;
        this.invoiceAttachmentSource = invoiceAttachmentSource;
        this.emailSender = emailSender;
        this.mailboxSendService = mailboxSendService;
        this.messageAttachmentService = messageAttachmentService;
        this.signatureService = signatureService;
        this.smsSender = smsSender;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
        this.inboundDomain = inboundDomain;
    }

    /** Queues the job when the transaction that saved the message commits, so the job finds the row. */
    void enqueueAfterCommit(UUID tenantId, UUID messageId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            jobScheduler.enqueue(() -> send(tenantId, messageId, 1));
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                jobScheduler.enqueue(() -> send(tenantId, messageId, 1));
            }
        });
    }

    /** One try of sending one message of one tenant. Safe to repeat: only a queued message is sent. */
    @Job(name = "Send one email or SMS", retries = 0)
    public void send(UUID tenantId, UUID messageId, int attempt) {
        Optional<Outgoing> found = tenantTransactionRunner.inTenant(
                tenantId, () -> sentMessageRepository.findById(messageId).map(SentMessage::outgoing));
        if (found.isEmpty() || !found.get().queued()) {
            return;
        }
        Outgoing outgoing = found.get();
        Delivered delivered;
        try {
            delivered = deliver(tenantId, messageId, outgoing);
        } catch (RuntimeException unexpected) {
            // Not a provider answer (for example the quote PDF could not be made): do not leave it queued for ever
            DeliveryException e = unexpected instanceof DeliveryException delivery
                    ? delivery
                    : new DeliveryException("INTERNAL_ERROR", false);
            if (!(unexpected instanceof DeliveryException)) {
                LOG.error(
                        "Message {} could not be sent: {}",
                        messageId,
                        unexpected.getClass().getSimpleName());
            }
            if (e.retryable() && attempt < MAX_ATTEMPTS) {
                int next = attempt + 1;
                LOG.warn("Message {} not handed over (code {}), try {} follows", messageId, e.code(), next);
                jobScheduler.schedule(
                        clock.instant().plus(Duration.ofMinutes(attempt)), () -> send(tenantId, messageId, next));
                return;
            }
            LOG.warn("Message {} failed (code {})", messageId, e.code());
            tenantTransactionRunner.inTenant(tenantId, () -> {
                // Locked: linking its conversation may file the message at the same moment (docs/adr/0019)
                sentMessageRepository.findAndLockById(messageId).ifPresent(message -> message.markFailed(e.code()));
                return null;
            });
            return;
        }
        tenantTransactionRunner.inTenant(tenantId, () -> {
            sentMessageRepository
                    .findAndLockById(messageId)
                    .ifPresent(message -> message.markSent(delivered.providerId(), delivered.via(), clock.instant()));
            return null;
        });
    }

    /**
     * Hands the message to its provider. The demo business (docs/adr/0024) sends nothing: its message is only marked
     * sent, so a visitor cannot write to a real person.
     */
    private Delivered deliver(UUID tenantId, UUID messageId, Outgoing outgoing) {
        if (demoTenantService.isDemo(tenantId)) {
            return new Delivered("demo-" + UUID.randomUUID(), SentVia.PLATFORM);
        }
        return outgoing.channel() == MessageChannel.EMAIL
                ? sendEmail(tenantId, messageId, outgoing)
                : new Delivered(sendSms(tenantId, outgoing), SentVia.PLATFORM);
    }

    /**
     * Sends from the business mailbox when the tenant has one (replies come back to it, so no reply address of
     * the platform), otherwise from the platform address (docs/adr/0018).
     */
    private Delivered sendEmail(UUID tenantId, UUID messageId, Outgoing outgoing) {
        Route route = tenantTransactionRunner.inTenant(tenantId, mailboxSendService::route);
        if (route == Route.NEEDS_RECONNECT) {
            throw new DeliveryException(MailboxSendService.NEEDS_RECONNECT, false);
        }
        Sender sender = sender(tenantId, outgoing.ownerId());
        List<Attachment> attachments = new ArrayList<>();
        if (outgoing.quoteId().isPresent()) {
            QuoteFile pdf = tenantTransactionRunner
                    .inTenant(
                            tenantId,
                            () -> quoteDocumentService.render(
                                    tenantId, outgoing.quoteId().get()))
                    .orElseThrow(() -> new DeliveryException("QUOTE_UNAVAILABLE", false));
            attachments.add(new Attachment("Quote " + pdf.number() + ".pdf", "application/pdf", pdf.content()));
        }
        if (outgoing.invoiceId().isPresent()) {
            InvoiceFile pdf = tenantTransactionRunner
                    .inTenant(
                            tenantId,
                            () -> invoiceAttachmentSource.render(
                                    outgoing.invoiceId().get()))
                    .orElseThrow(() -> new DeliveryException("INVOICE_UNAVAILABLE", false));
            attachments.add(new Attachment(pdf.fileName(), "application/pdf", pdf.content()));
        }
        attachments.addAll(tenantTransactionRunner.inTenant(tenantId, () -> messageAttachmentService.parts(messageId)));
        Optional<SignatureForEmail> html = outgoing.bodyHtml()
                .map(body -> tenantTransactionRunner.inTenant(
                        tenantId, () -> signatureService.inlinePictures(outgoing.ownerId(), body)));
        Optional<String> htmlBody = html.map(SignatureForEmail::html);
        List<InlinePart> inline = html.map(found -> found.pictures().stream()
                        .map(picture -> new InlinePart(picture.contentId(), picture.contentType(), picture.content()))
                        .toList())
                .orElse(List.of());
        Optional<String> replyTo = outgoing.replyToken()
                .filter(token -> !inboundDomain.isBlank())
                .map(token -> "reply+" + token + "@" + inboundDomain)
                .or(() -> Optional.of(sender.email()));
        List<String> earlier = outgoing.conversationId()
                .map(conversationId -> earlierMessageIds(tenantId, conversationId, outgoing.internetMessageId()))
                .orElse(List.of());
        Threading threading = new Threading(
                outgoing.internetMessageId(),
                earlier.isEmpty() ? Optional.empty() : Optional.of(earlier.getLast()),
                MessageIds.references(earlier));
        if (route == Route.MAILBOX) {
            OutgoingEmail email = new OutgoingEmail(
                    sender.name(),
                    outgoing.to(),
                    Optional.empty(),
                    outgoing.subject().orElse(""),
                    outgoing.body(),
                    attachments,
                    threading,
                    htmlBody,
                    inline);
            MailboxAccount account = tenantTransactionRunner
                    .inTenant(tenantId, mailboxSendService::account)
                    .orElseThrow(() -> new DeliveryException(MailboxSendService.NEEDS_RECONNECT, false));
            try {
                return new Delivered(mailboxSendService.send(account, email), SentVia.MAILBOX);
            } catch (DeliveryException e) {
                if (e.code().equals(MailboxSendService.NEEDS_RECONNECT)) {
                    tenantTransactionRunner.inTenant(tenantId, () -> {
                        mailboxSendService.markNeedsReconnect();
                        return null;
                    });
                }
                throw e;
            }
        }
        String providerId = emailSender.send(new OutgoingEmail(
                sender.name() + " (" + sender.businessName() + ")",
                outgoing.to(),
                replyTo,
                outgoing.subject().orElse(""),
                outgoing.body(),
                attachments,
                threading,
                htmlBody,
                inline));
        return new Delivered(providerId, SentVia.PLATFORM);
    }

    /** The id the provider gave the message, and the way it went out. */
    private record Delivered(String providerId, SentVia via) {}

    /**
     * The Message-IDs of the conversation's mail from before this message was queued, received and sent, oldest
     * first, so a retried send never names a newer mail. Plain SQL with the tenant and soft-delete conditions
     * written out; the job runs outside the request.
     */
    private List<String> earlierMessageIds(UUID tenantId, UUID conversationId, Optional<String> ownId) {
        return jdbcClient
                .sql("""
                        select message_id from (
                            select internet_message_id as message_id, received_at as at from inbox_messages
                            where tenant_id = :tenantId and conversation_id = :conversationId and deleted_at is null
                            union all
                            select internet_message_id, created_at from sent_messages
                            where tenant_id = :tenantId and conversation_id = :conversationId and deleted_at is null
                              and internet_message_id is not null and internet_message_id <> :ownId
                        ) thread
                        where at < coalesce(
                            (select own.created_at from sent_messages own
                             where own.tenant_id = :tenantId and own.internet_message_id = :ownId),
                            'infinity'::timestamptz)
                        order by at, message_id
                        """)
                .param("tenantId", tenantId)
                .param("conversationId", conversationId)
                .param("ownId", ownId.orElse(""))
                .query(String.class)
                .list();
    }

    private String sendSms(UUID tenantId, Outgoing outgoing) {
        Sender sender = sender(tenantId, outgoing.ownerId());
        return smsSender.send(new OutgoingSms(sender.businessName(), outgoing.to(), outgoing.body()));
    }

    /** Who sends and for which business. Plain SQL on the tenant's row and the member's own user row. */
    private Sender sender(UUID tenantId, UUID userId) {
        return jdbcClient
                .sql("""
                        select u.display_name, u.email, t.name
                        from users u, tenants t
                        where u.id = ? and t.id = ?
                        """)
                .params(userId, tenantId)
                .query((rs, row) -> new Sender(rs.getString(1), rs.getString(2), rs.getString(3)))
                .single();
    }

    private record Sender(String name, String email, String businessName) {}
}
