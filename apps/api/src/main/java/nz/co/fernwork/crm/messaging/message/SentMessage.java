package nz.co.fernwork.crm.messaging.message;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.template.MessageChannel;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * An email or SMS a member sent from a customer, lead or project (docs/domain-model.md, "Email, SMS and the
 * inbox"). It follows its record for access, like an activity, so it has no access-scope filter of its own;
 * owner and team record who sent it. A reply in a conversation of the shared mailbox that has no record yet has
 * no customer and no activity until the conversation is linked (docs/adr/0019); it follows the conversation
 * until then. Its text is personal information and is never logged.
 */
@Entity
@Table(name = "sent_messages")
public class SentMessage extends BaseEntity {

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "lead_id")
    private UUID leadId;

    @Column(name = "project_id")
    private UUID projectId;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "team_id", updatable = false)
    private UUID teamId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 30, updatable = false)
    private MessageChannel channel;

    @Column(name = "to_address", nullable = false, length = 256, updatable = false)
    private String toAddress;

    @Column(name = "subject", length = 300, updatable = false)
    private String subject;

    @Column(name = "body", nullable = false, updatable = false)
    private String body;

    @Column(name = "body_html", updatable = false)
    private String bodyHtml;

    @Column(name = "quote_id", updatable = false)
    private UUID quoteId;

    @Column(name = "invoice_id", updatable = false)
    private UUID invoiceId;

    @Column(name = "activity_id")
    private UUID activityId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private SentMessageStatus status;

    @Column(name = "error_code", length = 60)
    private String errorCode;

    @Column(name = "provider_message_id", length = 100)
    private String providerMessageId;

    @Column(name = "reply_token", length = 40, updatable = false)
    private String replyToken;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "conversation_id", updatable = false)
    private UUID conversationId;

    @Column(name = "internet_message_id", length = 300, updatable = false)
    private String internetMessageId;

    @Enumerated(EnumType.STRING)
    @Column(name = "sent_via", nullable = false, length = 30)
    private SentVia sentVia;

    protected SentMessage() {}

    static SentMessage queue(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            UUID ownerId,
            Optional<UUID> teamId,
            MessageChannel channel,
            String toAddress,
            Optional<String> subject,
            String body,
            Optional<String> bodyHtml,
            Optional<UUID> quoteId,
            Optional<UUID> invoiceId,
            UUID activityId,
            Optional<String> replyToken,
            Optional<UUID> conversationId,
            Optional<String> internetMessageId) {
        SentMessage message = new SentMessage();
        message.customerId = customerId;
        message.leadId = leadId.orElse(null);
        message.projectId = projectId.orElse(null);
        message.ownerId = ownerId;
        message.teamId = teamId.orElse(null);
        message.channel = channel;
        message.toAddress = toAddress;
        message.subject = subject.orElse(null);
        message.body = body;
        message.bodyHtml = bodyHtml.orElse(null);
        message.quoteId = quoteId.orElse(null);
        message.invoiceId = invoiceId.orElse(null);
        message.activityId = activityId;
        message.replyToken = replyToken.orElse(null);
        message.conversationId = conversationId.orElse(null);
        message.internetMessageId = internetMessageId.orElse(null);
        message.status = SentMessageStatus.QUEUED;
        message.sentVia = SentVia.PLATFORM;
        return message;
    }

    /** The provider (or the business mailbox) took it. Only a queued message can be sent. */
    void markSent(String newProviderMessageId, SentVia via, Instant now) {
        if (status != SentMessageStatus.QUEUED) {
            return;
        }
        status = SentMessageStatus.SENT;
        providerMessageId = newProviderMessageId;
        sentVia = via;
        sentAt = now;
    }

    /** Sent over the business mailbox, the only mail its delivery reports can be about. */
    boolean sentThroughMailbox() {
        return sentVia == SentVia.MAILBOX;
    }

    /** A delivery report came back for it (docs/adr/0018: through the business mailbox). */
    void markBounced() {
        if (status != SentMessageStatus.SENT && status != SentMessageStatus.DELIVERED) {
            return;
        }
        status = SentMessageStatus.BOUNCED;
        errorCode = "BOUNCE";
    }

    /** The provider refused it, or it could not be handed over after the last try. */
    void markFailed(String code) {
        if (status != SentMessageStatus.QUEUED) {
            return;
        }
        status = SentMessageStatus.FAILED;
        errorCode = code;
    }

    /**
     * An email answering a conversation of the shared mailbox that has no record yet (docs/adr/0019): no customer
     * and no activity until the conversation is linked, then {@link #fileOn} gives it both.
     */
    static SentMessage queueInConversation(
            UUID ownerId,
            Optional<UUID> teamId,
            String toAddress,
            String subject,
            String body,
            Optional<String> bodyHtml,
            Optional<String> replyToken,
            UUID conversationId,
            String internetMessageId) {
        SentMessage message = new SentMessage();
        message.ownerId = ownerId;
        message.teamId = teamId.orElse(null);
        message.channel = MessageChannel.EMAIL;
        message.toAddress = toAddress;
        message.subject = subject;
        message.body = body;
        message.bodyHtml = bodyHtml.orElse(null);
        message.replyToken = replyToken.orElse(null);
        message.conversationId = conversationId;
        message.internetMessageId = internetMessageId;
        message.status = SentMessageStatus.QUEUED;
        message.sentVia = SentVia.PLATFORM;
        return message;
    }

    /** Files a reply sent without a record on the record its conversation was linked to; CONFLICT when filed. */
    void fileOn(UUID customer, Optional<UUID> lead, Optional<UUID> project, UUID activity) {
        if (customerId != null) {
            throw new CrmException(ErrorCode.CONFLICT, "The message is on a record already");
        }
        customerId = customer;
        leadId = lead.orElse(null);
        projectId = project.orElse(null);
        activityId = activity;
    }

    Optional<UUID> getCustomerId() {
        return Optional.ofNullable(customerId);
    }

    Optional<UUID> getConversationId() {
        return Optional.ofNullable(conversationId);
    }

    UUID getOwnerId() {
        return ownerId;
    }

    Optional<UUID> getTeamId() {
        return Optional.ofNullable(teamId);
    }

    /** The first line is the subject, then the text, so the activity reads like the email. */
    String activityText() {
        return (Optional.ofNullable(subject).orElse("") + "\n\n" + body).strip();
    }

    Optional<UUID> getLeadId() {
        return Optional.ofNullable(leadId);
    }

    Optional<UUID> getProjectId() {
        return Optional.ofNullable(projectId);
    }

    /** The data the sending job needs; read inside the tenant, used outside the transaction. */
    record Outgoing(
            MessageChannel channel,
            String to,
            Optional<String> subject,
            String body,
            Optional<String> bodyHtml,
            Optional<UUID> quoteId,
            Optional<UUID> invoiceId,
            Optional<String> replyToken,
            UUID ownerId,
            Optional<UUID> conversationId,
            Optional<String> internetMessageId,
            boolean queued) {}

    Outgoing outgoing() {
        return new Outgoing(
                channel,
                toAddress,
                Optional.ofNullable(subject),
                body,
                Optional.ofNullable(bodyHtml),
                Optional.ofNullable(quoteId),
                Optional.ofNullable(invoiceId),
                Optional.ofNullable(replyToken),
                ownerId,
                Optional.ofNullable(conversationId),
                Optional.ofNullable(internetMessageId),
                status == SentMessageStatus.QUEUED);
    }
}
