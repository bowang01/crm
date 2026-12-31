package nz.co.fernwork.crm.inbox.message;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.MailFile;
import nz.co.fernwork.crm.messaging.spi.MailFolder;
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

    @Column(name = "body_html")
    private String bodyHtml;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, length = 30, updatable = false)
    private MailDirection direction;

    @Column(name = "to_email", length = 256)
    private String toEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "mailbox_folder", length = 30, updatable = false)
    private MailFolder mailboxFolder;

    @Column(name = "mailbox_uid_validity", updatable = false)
    private Long mailboxUidValidity;

    @Column(name = "mailbox_uid", updatable = false)
    private Long mailboxUid;

    @Column(name = "mailbox_seen_pending", nullable = false)
    private boolean mailboxSeenPending;

    protected InboxMessage() {}

    /**
     * What arrived, as the webhook or the mailbox sync parsed it.
     *
     * @param attachmentNames names of the files that were not read
     * @param html the HTML, cleaned with {@link nz.co.fernwork.crm.shared.mail.EmailHtml#cleanReceived}
     * @param files the file parts read, not checked yet (docs/adr/0019)
     */
    public record Received(
            String fromEmail,
            Optional<String> fromName,
            Optional<String> subject,
            String body,
            List<String> attachmentNames,
            String internetMessageId,
            Instant receivedAt,
            Optional<String> inReplyTo,
            List<String> referenceIds,
            Optional<String> html,
            List<MailFile> files) {}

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
        message.bodyHtml = received.html().orElse(null);
        message.attachmentNames = received.attachmentNames();
        message.internetMessageId = received.internetMessageId();
        message.receivedAt = received.receivedAt();
        message.replyToSentId = replyToSentId.orElse(null);
        message.direction = MailDirection.IN;
        return message;
    }

    /** Mail read from the business mailbox's INBOX (docs/adr/0018); its UID is kept to mark it read there. */
    public static InboxMessage receiveFromMailbox(Received received, UUID conversationId, long uidValidity, long uid) {
        InboxMessage message = receive(received, Optional.empty(), conversationId);
        message.mailboxFolder = MailFolder.INBOX;
        message.mailboxUidValidity = uidValidity;
        message.mailboxUid = uid;
        return message;
    }

    /**
     * Mail written in the business mailbox itself, read from its Sent folder (docs/adr/0018). Shown on the
     * business side of the conversation; it is read already.
     */
    public static InboxMessage sentFromMailbox(
            Received written, String toEmail, UUID conversationId, long uidValidity, long uid) {
        InboxMessage message = receive(written, Optional.empty(), conversationId);
        message.direction = MailDirection.OUT;
        message.toEmail = toEmail;
        message.mailboxFolder = MailFolder.SENT;
        message.mailboxUidValidity = uidValidity;
        message.mailboxUid = uid;
        message.readAt = written.receivedAt();
        return message;
    }

    /** Files of the mail that were not kept (docs/adr/0019) are listed by name, like those that were not read. */
    void notKept(List<String> names) {
        if (!names.isEmpty()) {
            List<String> all = new java.util.ArrayList<>(attachmentNames);
            all.addAll(names);
            attachmentNames = List.copyOf(all.subList(0, Math.min(all.size(), 40)));
        }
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

    /** Read in the CRM; mail from the business mailbox is then marked read there too (one way only). */
    void markRead(Instant now) {
        if (readAt == null) {
            readAt = now;
            mailboxSeenPending = mailboxFolder == MailFolder.INBOX;
        }
    }

    /** Marked read in the business mailbox, or its UID no longer names it there. */
    void seenInMailbox() {
        mailboxSeenPending = false;
    }

    Optional<Long> getMailboxUidValidity() {
        return Optional.ofNullable(mailboxUidValidity);
    }

    Optional<Long> getMailboxUid() {
        return Optional.ofNullable(mailboxUid);
    }

    MailDirection getDirection() {
        return direction;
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

    Optional<String> getBodyHtml() {
        return Optional.ofNullable(bodyHtml);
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
