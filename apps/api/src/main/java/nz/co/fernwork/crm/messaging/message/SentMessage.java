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

/**
 * An email or SMS a member sent from a customer, lead or project (docs/domain-model.md, "Email, SMS and the
 * inbox"). It follows its record for access, like an activity, so it has no access-scope filter of its own;
 * owner and team record who sent it. Its text is personal information and is never logged.
 */
@Entity
@Table(name = "sent_messages")
public class SentMessage extends BaseEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "lead_id", updatable = false)
    private UUID leadId;

    @Column(name = "project_id", updatable = false)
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

    @Column(name = "quote_id", updatable = false)
    private UUID quoteId;

    @Column(name = "invoice_id", updatable = false)
    private UUID invoiceId;

    @Column(name = "activity_id", nullable = false, updatable = false)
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
        message.quoteId = quoteId.orElse(null);
        message.invoiceId = invoiceId.orElse(null);
        message.activityId = activityId;
        message.replyToken = replyToken.orElse(null);
        message.conversationId = conversationId.orElse(null);
        message.internetMessageId = internetMessageId.orElse(null);
        message.status = SentMessageStatus.QUEUED;
        return message;
    }

    /** The provider took it. Only a queued message can be sent. */
    void markSent(String newProviderMessageId, Instant now) {
        if (status != SentMessageStatus.QUEUED) {
            return;
        }
        status = SentMessageStatus.SENT;
        providerMessageId = newProviderMessageId;
        sentAt = now;
    }

    /** The provider refused it, or it could not be handed over after the last try. */
    void markFailed(String code) {
        if (status != SentMessageStatus.QUEUED) {
            return;
        }
        status = SentMessageStatus.FAILED;
        errorCode = code;
    }

    /** The data the sending job needs; read inside the tenant, used outside the transaction. */
    record Outgoing(
            MessageChannel channel,
            String to,
            Optional<String> subject,
            String body,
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
                Optional.ofNullable(quoteId),
                Optional.ofNullable(invoiceId),
                Optional.ofNullable(replyToken),
                ownerId,
                Optional.ofNullable(conversationId),
                Optional.ofNullable(internetMessageId),
                status == SentMessageStatus.QUEUED);
    }
}
