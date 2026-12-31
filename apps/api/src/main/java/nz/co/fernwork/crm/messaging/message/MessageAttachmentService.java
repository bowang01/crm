package nz.co.fernwork.crm.messaging.message;

import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.StoredFileService;
import nz.co.fernwork.crm.activities.spi.StoredFileService.CheckedFile;
import nz.co.fernwork.crm.messaging.message.dto.MessageAttachmentResponse;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.shared.mail.EmailSender.Attachment;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Files uploaded for an email (docs/adr/0018), with the checks of ADR 0005. Before sending only the uploader
 * sees a file; once sent, everybody who may open one of the message's records.
 */
@Service
public class MessageAttachmentService {

    /** How long an upload waits to be sent before it is removed. */
    static final Duration UNSENT_KEPT = Duration.ofDays(1);

    private final MessageAttachmentRepository attachmentRepository;
    private final SentMessageRepository sentMessageRepository;
    private final StoredFileService storedFileService;
    private final WorkRecordService workRecordService;
    private final CurrentUser currentUser;
    private final Clock clock;

    MessageAttachmentService(
            MessageAttachmentRepository attachmentRepository,
            SentMessageRepository sentMessageRepository,
            StoredFileService storedFileService,
            WorkRecordService workRecordService,
            CurrentUser currentUser,
            Clock clock) {
        this.attachmentRepository = attachmentRepository;
        this.sentMessageRepository = sentMessageRepository;
        this.storedFileService = storedFileService;
        this.workRecordService = workRecordService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** A file's content for a download. */
    public record Content(String fileName, String contentType, long sizeBytes, InputStream stream) {}

    @Transactional
    public MessageAttachmentResponse upload(MultipartFile upload) {
        CurrentMember member = currentUser.requireMember();
        CheckedFile file = storedFileService.check(upload);
        MessageAttachment.checkSize(file.content().length);
        String key = storedFileService.storeInTransaction(member.tenantId(), file.content());
        MessageAttachment attachment = attachmentRepository.save(MessageAttachment.upload(
                file.fileName(), file.contentType(), file.content().length, key, member.userId(), member.teamId()));
        attachmentRepository.flush();
        return response(attachment);
    }

    /** Removes the member's own upload before it is sent. */
    @Transactional
    public void remove(UUID id) {
        MessageAttachment attachment = ownUnsent(id);
        attachment.remove(clock.instant());
        storedFileService.deleteAfterCommit(attachment.getStorageKey());
    }

    @Transactional(readOnly = true)
    public Content content(UUID id) {
        MessageAttachment attachment =
                attachmentRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (attachment.getSentMessageId().isEmpty()) {
            ownUnsent(id);
        } else {
            SentMessage message = sentMessageRepository
                    .findById(attachment.getSentMessageId().get())
                    .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
            if (message.getCustomerId().isEmpty()) {
                // A reply whose conversation has no record yet follows the shared mailbox (docs/adr/0019)
                if (!currentUser.requireMember().may(Permission.USE_INBOX)) {
                    throw new CrmException(ErrorCode.NOT_FOUND);
                }
            } else if (workRecordService
                    .openRecords(message.getCustomerId().get(), message.getLeadId(), message.getProjectId())
                    .isEmpty()) {
                throw new CrmException(ErrorCode.NOT_FOUND);
            }
        }
        return new Content(
                attachment.getFileName(),
                attachment.getContentType(),
                attachment.getSizeBytes(),
                storedFileService.open(attachment.getStorageKey()));
    }

    /** Checks the sender's chosen uploads and makes them part of the message. */
    @Transactional(propagation = Propagation.MANDATORY)
    void attach(List<UUID> ids, UUID senderId, UUID messageId) {
        if (ids.isEmpty()) {
            return;
        }
        List<MessageAttachment> found = attachmentRepository.findAllByIds(ids);
        MessageAttachment.checkChosen(ids, found, senderId);
        found.forEach(file -> file.attachTo(messageId));
    }

    /** The files of a sent message as email parts, for the sending job. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    List<Attachment> parts(UUID messageId) {
        return attachmentRepository.findBySentMessage(messageId).stream()
                .map(file -> new Attachment(
                        file.getFileName(), file.getContentType(), storedFileService.read(file.getStorageKey())))
                .toList();
    }

    /** Removes the uploads of the current tenant that waited more than a day; returns how many. */
    @Transactional(propagation = Propagation.MANDATORY)
    int removeUnsent(int max) {
        Instant now = clock.instant();
        List<MessageAttachment> old = attachmentRepository.findUnsentBefore(now.minus(UNSENT_KEPT), Limit.of(max));
        for (MessageAttachment attachment : old) {
            attachment.remove(now);
            storedFileService.deleteAfterCommit(attachment.getStorageKey());
        }
        return old.size();
    }

    private MessageAttachment ownUnsent(UUID id) {
        UUID userId = currentUser.requireMember().userId();
        return attachmentRepository
                .findById(id)
                .filter(file -> file.getOwnerId().equals(userId)
                        && file.getSentMessageId().isEmpty())
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private static MessageAttachmentResponse response(MessageAttachment attachment) {
        return new MessageAttachmentResponse(
                attachment.getId(), attachment.getFileName(), attachment.getContentType(), attachment.getSizeBytes());
    }
}
