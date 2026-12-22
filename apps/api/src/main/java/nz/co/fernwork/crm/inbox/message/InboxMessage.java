package nz.co.fernwork.crm.inbox.message;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Mail that reached the business's inbox address (docs/domain-model.md, "Email, SMS and the inbox"). Nobody owns
 * it until a member saves it to a record, so it has no access-scope filter; the role switch decides who sees it.
 * The text is personal information and is never logged.
 */
@Entity
@Table(name = "inbox_messages")
public class InboxMessage extends BaseEntity {

    @Column(name = "from_email", nullable = false, length = 256)
    private String fromEmail;

    @Column(name = "from_name", length = 200)
    private String fromName;

    @Column(name = "subject", length = 500)
    private String subject;

    @Column(name = "body", nullable = false)
    private String body;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attachment_names", nullable = false)
    private List<String> attachmentNames;

    @Column(name = "internet_message_id", nullable = false, length = 300, updatable = false)
    private String internetMessageId;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "reply_to_sent_id", updatable = false)
    private UUID replyToSentId;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "lead_id")
    private UUID leadId;

    @Column(name = "project_id")
    private UUID projectId;

    @Column(name = "activity_id")
    private UUID activityId;

    @Column(name = "saved_at")
    private Instant savedAt;

    @Column(name = "saved_by_id")
    private UUID savedById;

    @Column(name = "conversation_id", updatable = false)
    private UUID conversationId;

    @Column(name = "in_reply_to", length = 300, updatable = false)
    private String inReplyTo;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reference_ids", nullable = false, updatable = false)
    private List<String> referenceIds;

    protected InboxMessage() {}

    /** What arrived, as the webhook parsed it. */
    public record Received(
            String fromEmail,
            Optional<String> fromName,
            Optional<String> subject,
            String body,
            List<String> attachmentNames,
            String internetMessageId,
            Instant receivedAt,
            Optional<String> inReplyTo,
            List<String> referenceIds) {}

    /** A received message in its conversation. */
    public static InboxMessage receive(Received received, Optional<UUID> replyToSentId, UUID conversationId) {
        InboxMessage message = new InboxMessage();
        message.conversationId = conversationId;
        message.inReplyTo = received.inReplyTo().orElse(null);
        message.referenceIds = List.copyOf(received.referenceIds());
        message.fromEmail = received.fromEmail();
        message.fromName = received.fromName().orElse(null);
        message.subject = received.subject().orElse(null);
        message.body = received.body();
        message.attachmentNames = received.attachmentNames();
        message.internetMessageId = received.internetMessageId();
        message.receivedAt = received.receivedAt();
        message.replyToSentId = replyToSentId.orElse(null);
        return message;
    }

    /** Filed as the answer to a sent message: saved to its record, by nobody. */
    public void fileAsReply(UUID customer, Optional<UUID> lead, Optional<UUID> project, UUID activity, Instant now) {
        customerId = customer;
        leadId = lead.orElse(null);
        projectId = project.orElse(null);
        activityId = activity;
        savedAt = now;
    }

    /** A message is saved once. */
    void saveTo(UUID customer, Optional<UUID> lead, Optional<UUID> project, UUID activity, UUID member, Instant now) {
        if (activityId != null) {
            throw new CrmException(ErrorCode.CONFLICT, "The message is saved already");
        }
        fileAsReply(customer, lead, project, activity, now);
        savedById = member;
    }

    void markRead(Instant now) {
        if (readAt == null) {
            readAt = now;
        }
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    String getFromEmail() {
        return fromEmail;
    }

    String getSubject() {
        return subject;
    }

    String getBody() {
        return body;
    }

    Instant getReceivedAt() {
        return receivedAt;
    }

    boolean isSaved() {
        return activityId != null;
    }

    UUID getConversationId() {
        return conversationId;
    }
}
