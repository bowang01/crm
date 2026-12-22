package nz.co.fernwork.crm.messaging.spi;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.conversation.ConversationService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Conversations for the inbox module (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md): received mail
 * joins or starts one, a member links one to a record, junk is deleted. The inbox checks who may see a
 * conversation before it calls; the rules of a conversation itself are kept here.
 */
@Service
public class InboxConversationService {

    private final ConversationService conversationService;

    InboxConversationService(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    /** What a conversation is linked to. */
    public record Link(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Optional<UUID> ownerId,
            Optional<UUID> teamId) {

        /** The record to send a reply from: the lead, else the project, else the customer. */
        public Subject subject() {
            if (leadId.isPresent()) {
                return new Subject(Optional.empty(), leadId, Optional.empty());
            }
            if (projectId.isPresent()) {
                return new Subject(Optional.empty(), Optional.empty(), projectId);
            }
            return new Subject(Optional.of(customerId), Optional.empty(), Optional.empty());
        }
    }

    /** The parts of a conversation the inbox and the sender need. */
    public record Summary(
            UUID id, Mailbox mailbox, String outsideEmail, Optional<String> subject, Optional<Link> link) {}

    /** An email a member sent in a conversation; status is QUEUED, SENT, DELIVERED, FAILED or BOUNCED. */
    public record SentEmail(
            UUID id,
            Optional<String> subject,
            String body,
            String status,
            Optional<String> errorCode,
            Optional<String> senderName,
            Instant at) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Summary> find(UUID id) {
        return conversationService.find(id);
    }

    /** The newest sent emails of a conversation, at most limit, newest first. The caller checked access. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<SentEmail> sentEmails(UUID conversationId, int limit) {
        return conversationService.sentEmails(conversationId, limit);
    }

    /** How many emails were sent in the conversation. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long countSent(UUID conversationId) {
        return conversationService.countSent(conversationId);
    }

    /** The conversation a received message joins, if any (see ConversationService.findForReceived). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> findForReceived(String fromEmail, Optional<UUID> answersSentId, List<String> namedIds) {
        return conversationService.findForReceived(fromEmail, answersSentId, namedIds);
    }

    /** Adds a received message to the conversation found, or starts a new shared one; returns its id. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID received(
            Optional<UUID> found, String fromEmail, Optional<String> fromName, Optional<String> subject, Instant at) {
        return conversationService.received(found, fromEmail, fromName, subject, at);
    }

    /** Links the conversation to the record the caller locked; CONFLICT when it is linked already. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void link(UUID id, WorkRecord record, Optional<UUID> linkedBy) {
        conversationService.link(id, record, linkedBy);
    }

    /** Deletes an unlinked conversation without replies; CONFLICT otherwise. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(UUID id) {
        conversationService.delete(id);
    }
}
