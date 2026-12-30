package nz.co.fernwork.crm.messaging.conversation;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService.Link;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService.SentEmail;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService.SentFile;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService.Summary;
import nz.co.fernwork.crm.messaging.spi.Mailbox;
import nz.co.fernwork.crm.messaging.spi.UnlinkedReplyGuard;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.shared.mail.EmailHtml;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds, starts and links conversations (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). Callers
 * check who may see a conversation; this class keeps its rules: received mail joins by the answered message, then
 * by the Message-IDs it names, always with the same outside address, and a conversation is linked once. Lock
 * order: the customer, the lead or project, then the conversation.
 */
@Service
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final EntityManager entityManager;
    private final Clock clock;
    private final List<UnlinkedReplyGuard> unlinkedReplyGuards;

    ConversationService(
            ConversationRepository conversationRepository,
            EntityManager entityManager,
            Clock clock,
            List<UnlinkedReplyGuard> unlinkedReplyGuards) {
        this.conversationRepository = conversationRepository;
        this.entityManager = entityManager;
        this.clock = clock;
        this.unlinkedReplyGuards = unlinkedReplyGuards;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Summary> find(UUID id) {
        return conversationRepository.findById(id).map(ConversationService::summary);
    }

    /**
     * The shared conversation a received message joins, if any: the one of the sent message it answers, then the
     * newest one holding a message it names in In-Reply-To or References. Only with the same outside address,
     * so a forwarded mail never lands in a customer's conversation.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> findForReceived(String fromEmail, Optional<UUID> answersSentId, List<String> namedIds) {
        String email = fromEmail.strip().toLowerCase(Locale.ROOT);
        Optional<UUID> byReply = answersSentId
                .flatMap(sentId -> entityManager
                        .createQuery(
                                "select message.conversationId from SentMessage message where message.id = :id",
                                UUID.class)
                        .setParameter("id", sentId)
                        .getResultStream()
                        .filter(java.util.Objects::nonNull)
                        .findFirst())
                .flatMap(conversationRepository::findById)
                .filter(conversation -> conversation.getMailbox() == Mailbox.SHARED && conversation.isWith(email))
                .map(Conversation::getId);
        if (byReply.isPresent() || namedIds.isEmpty()) {
            return byReply;
        }
        return entityManager
                .createQuery("""
                        select conversation.id from Conversation conversation
                        where conversation.mailbox = :mailbox and lower(conversation.outsideEmail) = :email
                          and (exists (select 1 from SentMessage sent
                                       where sent.conversationId = conversation.id
                                         and sent.internetMessageId in :ids)
                               or exists (select 1 from InboxMessage received
                                          where received.conversationId = conversation.id
                                            and received.internetMessageId in :ids))
                        order by conversation.lastMessageAt desc, conversation.id desc""", UUID.class)
                .setParameter("mailbox", Mailbox.SHARED)
                .setParameter("email", email)
                .setParameter("ids", namedIds)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    /**
     * Adds a received message to the conversation found for it, or starts a new shared one; returns its id. The
     * caller has locked the customer first when the conversation is linked. The locked conversation is read again,
     * so find gives what was committed before the lock (a link made meanwhile) and the caller can check it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID received(
            Optional<UUID> found, String fromEmail, Optional<String> fromName, Optional<String> subject, Instant at) {
        Optional<Conversation> existing = found.flatMap(conversationRepository::findAndLockById);
        existing.ifPresent(entityManager::refresh);
        if (existing.isPresent()) {
            existing.get().messageAt(at, fromName);
            return existing.get().getId();
        }
        Conversation started =
                conversationRepository.save(Conversation.start(Mailbox.SHARED, fromEmail, fromName, subject, at));
        conversationRepository.flush();
        return started.getId();
    }

    /** A new shared conversation on the record an email is sent from, owned like that record. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID startForSent(WorkRecord record, String to, String subject) {
        Instant now = clock.instant();
        Conversation conversation = Conversation.start(Mailbox.SHARED, to, Optional.empty(), Optional.of(subject), now);
        conversation.link(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                record.ownerId(),
                record.teamId(),
                Optional.empty(),
                now);
        Conversation saved = conversationRepository.save(conversation);
        conversationRepository.flush();
        return saved.getId();
    }

    /**
     * A reply is added to a linked conversation, after the caller locked its record. VALIDATION_FAILED when the
     * conversation is not linked, is linked to another record, or the address is not its outside address.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void replied(UUID id, WorkRecord record, String to) {
        Conversation conversation =
                conversationRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        boolean sameRecord = conversation.getCustomerId().equals(Optional.of(record.customerId()))
                && (record.leadId().isEmpty() || record.leadId().equals(conversation.getLeadId()))
                && (record.projectId().isEmpty() || record.projectId().equals(conversation.getProjectId()));
        if (!sameRecord) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The conversation is not on this record");
        }
        if (!conversation.isWith(to)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A reply goes to the address of the conversation");
        }
        conversation.messageAt(clock.instant(), Optional.empty());
    }

    /**
     * A reply is added to a conversation of the shared mailbox that has no record (docs/adr/0019); the
     * conversation is locked. VALIDATION_FAILED when it is linked (the reply is then sent from its record), is not
     * in the shared mailbox, or the address is not its outside address.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void repliedUnlinked(UUID id, String to) {
        Conversation conversation =
                conversationRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (conversation.isLinked()) {
            // A colleague linked it while the reply was written: the page reloads and replies from the record
            throw new CrmException(ErrorCode.CONFLICT, "The conversation was linked to a record");
        }
        if (conversation.getMailbox() != Mailbox.SHARED) {
            throw new CrmException(
                    ErrorCode.VALIDATION_FAILED, "Only a shared conversation is answered without a record");
        }
        if (!conversation.isWith(to)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A reply goes to the address of the conversation");
        }
        unlinkedReplyGuards.forEach(guard -> guard.check(id));
        conversation.messageAt(clock.instant(), Optional.empty());
    }

    /** Links a conversation to the record the caller locked. CONFLICT when it is linked already. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void link(UUID id, WorkRecord record, Optional<UUID> linkedBy) {
        Conversation conversation =
                conversationRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        conversation.link(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                record.ownerId(),
                record.teamId(),
                linkedBy,
                clock.instant());
        conversationRepository.flush();
    }

    /** Deletes an unlinked conversation nobody wrote to; CONFLICT otherwise. The caller deletes its messages. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(UUID id) {
        Conversation conversation =
                conversationRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        boolean answered = !entityManager
                .createQuery("select 1 from SentMessage sent where sent.conversationId = :id", Integer.class)
                .setParameter("id", id)
                .setMaxResults(1)
                .getResultList()
                .isEmpty();
        if (conversation.isLinked() || answered) {
            throw new CrmException(ErrorCode.CONFLICT, "Only an unlinked conversation without replies can be deleted");
        }
        conversation.delete(clock.instant());
        conversationRepository.flush();
    }

    /** The newest sent emails of a conversation, newest first; JPQL, so the tenant and soft-delete filters apply. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<SentEmail> sentEmails(UUID conversationId, int limit) {
        List<Object[]> rows = entityManager
                .createQuery("""
                        select message.id, message.subject, message.body, cast(message.status as String),
                               message.errorCode, owner.displayName, message.createdAt,
                               case when message.bodyHtml is not null then true else false end
                        from SentMessage message
                        left join UserAccount owner on owner.id = message.ownerId
                        where message.conversationId = :id
                        order by message.createdAt desc, message.id desc""", Object[].class)
                .setParameter("id", conversationId)
                .setMaxResults(limit)
                .getResultList();
        Map<UUID, List<SentFile>> files =
                sentFiles(rows.stream().map(row -> (UUID) row[0]).toList());
        return rows.stream()
                .map(row -> new SentEmail(
                        (UUID) row[0],
                        Optional.ofNullable((String) row[1]),
                        (String) row[2],
                        (String) row[3],
                        Optional.ofNullable((String) row[4]),
                        Optional.ofNullable((String) row[5]),
                        (Instant) row[6],
                        (Boolean) row[7],
                        files.getOrDefault((UUID) row[0], List.of())))
                .toList();
    }

    /** The files of these sent messages, by message, in the order they were uploaded. */
    private Map<UUID, List<SentFile>> sentFiles(List<UUID> messageIds) {
        Map<UUID, List<SentFile>> files = new HashMap<>();
        if (messageIds.isEmpty()) {
            return files;
        }
        for (Object[] row : entityManager
                .createQuery("""
                        select file.sentMessageId, file.id, file.fileName, file.contentType, file.sizeBytes
                        from MessageAttachment file where file.sentMessageId in :ids order by file.id""", Object[].class)
                .setParameter("ids", messageIds)
                .getResultList()) {
            files.computeIfAbsent((UUID) row[0], id -> new ArrayList<>())
                    .add(new SentFile((UUID) row[1], (String) row[2], (String) row[3], (Long) row[4]));
        }
        return files;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> sentHtml(UUID conversationId, UUID messageId) {
        return entityManager
                .createQuery(
                        "select message.bodyHtml from SentMessage message"
                                + " where message.id = :id and message.conversationId = :conversationId",
                        String.class)
                .setParameter("id", messageId)
                .setParameter("conversationId", conversationId)
                .getResultStream()
                .filter(java.util.Objects::nonNull)
                .findFirst()
                // Signature pictures are their owner's only (and may be gone): the thread leaves them out
                .map(html -> EmailHtml.keepSignatureImages(html, Set.of()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long countSent(UUID conversationId) {
        return entityManager
                .createQuery(
                        "select count(message) from SentMessage message where message.conversationId = :id", Long.class)
                .setParameter("id", conversationId)
                .getSingleResult();
    }

    /** The activities filed for the emails sent in these conversations, by conversation. */
    public Map<UUID, List<UUID>> sentActivityIds(Collection<UUID> conversationIds) {
        if (conversationIds.isEmpty()) {
            return Map.of();
        }
        return entityManager
                .createQuery(
                        "select message.conversationId, message.activityId from SentMessage message"
                                + " where message.conversationId in :ids and message.activityId is not null",
                        Object[].class)
                .setParameter("ids", conversationIds)
                .getResultList()
                .stream()
                .collect(Collectors.groupingBy(
                        row -> (UUID) row[0], Collectors.mapping(row -> (UUID) row[1], Collectors.toList())));
    }

    private static Summary summary(Conversation conversation) {
        Optional<Link> link = conversation
                .getCustomerId()
                .map(customerId -> new Link(
                        customerId,
                        conversation.getLeadId(),
                        conversation.getProjectId(),
                        conversation.getOwnerId(),
                        conversation.getTeamId()));
        return new Summary(
                conversation.getId(),
                conversation.getMailbox(),
                conversation.getOutsideEmail(),
                Optional.ofNullable(conversation.getSubject()),
                link);
    }
}
