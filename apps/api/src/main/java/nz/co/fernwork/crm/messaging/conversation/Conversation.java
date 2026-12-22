package nz.co.fernwork.crm.messaging.conversation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.Mailbox;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * One email exchange between the business and one outside address (docs/domain-model.md, "Conversations and
 * personal mailboxes"). It has no access-scope filter: an unlinked one is seen by the mailbox rules, a linked one
 * follows its record, and the services check that. Owner and team mirror the linked record's. Its subject and
 * addresses are personal information and are never logged.
 */
@Entity
@Table(name = "conversations")
public class Conversation extends BaseEntity {

    static final int MAX_SUBJECT = 500;
    static final int MAX_NAME = 200;

    @Enumerated(EnumType.STRING)
    @Column(name = "mailbox", nullable = false, length = 30, updatable = false)
    private Mailbox mailbox;

    @Column(name = "outside_email", nullable = false, length = 256)
    private String outsideEmail;

    @Column(name = "outside_name", length = 200)
    private String outsideName;

    @Column(name = "subject", length = 500, updatable = false)
    private String subject;

    @Column(name = "last_message_at", nullable = false)
    private Instant lastMessageAt;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "lead_id")
    private UUID leadId;

    @Column(name = "project_id")
    private UUID projectId;

    @Column(name = "owner_id")
    private UUID ownerId;

    @Column(name = "team_id")
    private UUID teamId;

    @Column(name = "linked_at")
    private Instant linkedAt;

    @Column(name = "linked_by_id")
    private UUID linkedById;

    protected Conversation() {}

    /** A new, unlinked conversation that starts with a message at that time. */
    static Conversation start(
            Mailbox mailbox, String outsideEmail, Optional<String> outsideName, Optional<String> subject, Instant at) {
        Conversation conversation = new Conversation();
        conversation.mailbox = mailbox;
        conversation.outsideEmail = outsideEmail;
        conversation.outsideName = outsideName.map(name -> cut(name, MAX_NAME)).orElse(null);
        conversation.subject = subject.map(text -> cut(text, MAX_SUBJECT)).orElse(null);
        conversation.lastMessageAt = at;
        return conversation;
    }

    /**
     * Links it to a record, whose owner and team it takes. A conversation is linked once: CONFLICT when it is
     * linked already. The lead or project needs the customer it belongs to.
     */
    void link(
            UUID customer,
            Optional<UUID> lead,
            Optional<UUID> project,
            Optional<UUID> owner,
            Optional<UUID> team,
            Optional<UUID> linkedBy,
            Instant now) {
        if (isLinked()) {
            throw new CrmException(ErrorCode.CONFLICT, "The conversation is linked already");
        }
        customerId = customer;
        leadId = lead.orElse(null);
        projectId = project.orElse(null);
        ownerId = owner.orElse(null);
        teamId = team.orElse(null);
        linkedById = linkedBy.orElse(null);
        linkedAt = now;
    }

    /** A message was added at that time; the newest time orders the lists. The first name that comes is kept. */
    void messageAt(Instant at, Optional<String> name) {
        if (at.isAfter(lastMessageAt)) {
            lastMessageAt = at;
        }
        if (outsideName == null) {
            outsideName = name.filter(text -> !text.isBlank())
                    .map(text -> cut(text, MAX_NAME))
                    .orElse(null);
        }
    }

    /** Whether mail from this address belongs on this conversation's side; case is ignored. */
    boolean isWith(String email) {
        return outsideEmail.toLowerCase(Locale.ROOT).equals(email.strip().toLowerCase(Locale.ROOT));
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    boolean isLinked() {
        return customerId != null;
    }

    Mailbox getMailbox() {
        return mailbox;
    }

    String getOutsideEmail() {
        return outsideEmail;
    }

    String getSubject() {
        return subject;
    }

    Optional<String> getOutsideName() {
        return Optional.ofNullable(outsideName);
    }

    Instant getLastMessageAt() {
        return lastMessageAt;
    }

    Optional<UUID> getCustomerId() {
        return Optional.ofNullable(customerId);
    }

    Optional<UUID> getLeadId() {
        return Optional.ofNullable(leadId);
    }

    Optional<UUID> getProjectId() {
        return Optional.ofNullable(projectId);
    }

    Optional<UUID> getOwnerId() {
        return Optional.ofNullable(ownerId);
    }

    Optional<UUID> getTeamId() {
        return Optional.ofNullable(teamId);
    }

    private static String cut(String text, int max) {
        String stripped = text.strip();
        return stripped.length() > max ? stripped.substring(0, max) : stripped;
    }
}
