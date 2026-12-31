package nz.co.fernwork.crm.activities.attachment;

import java.io.InputStream;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.attachment.dto.AttachmentResponse;
import nz.co.fernwork.crm.activities.attachment.dto.AttachmentResponse.UploaderResponse;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Stores files and photos on customers, leads and projects and hands them out to whoever may open that
 * record. Only whoever uploaded a file, or an admin, deletes it. Adding takes the locks of
 * docs/architecture.md, "Records of one customer". The content is kept by the FileStorage
 * (docs/adr/0005-file-storage.md).
 */
@Service
public class AttachmentService {

    /** The content of an attachment, to send to the member. The caller closes the stream. */
    record Content(String fileName, String contentType, long sizeBytes, InputStream stream) {}

    private final AttachmentRepository attachmentRepository;
    private final AttachmentQueries attachmentQueries;
    private final FileStorage fileStorage;
    private final WorkRecordService workRecordService;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;

    AttachmentService(
            AttachmentRepository attachmentRepository,
            AttachmentQueries attachmentQueries,
            FileStorage fileStorage,
            WorkRecordService workRecordService,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock) {
        this.attachmentRepository = attachmentRepository;
        this.attachmentQueries = attachmentQueries;
        this.fileStorage = fileStorage;
        this.workRecordService = workRecordService;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** The attachments of one record the member may open, newest first. */
    @Transactional(readOnly = true)
    public PageResponse<AttachmentResponse> list(Subject subject, PageParams page) {
        CurrentMember member = currentUser.requireMember();
        workRecordService.open(subject);
        PageResponse<AttachmentRow> rows = subject.leadId().isPresent()
                ? attachmentQueries.listForLead(subject.leadId().get(), page)
                : subject.projectId().isPresent()
                        ? attachmentQueries.listForProject(subject.projectId().get(), page)
                        : attachmentQueries.listForCustomer(subject.customerId().get(), page);
        return new PageResponse<>(
                rows.items().stream().map(row -> response(row, member)).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    @Transactional
    AttachmentResponse upload(Subject subject, UploadedFile file) {
        CurrentMember member = currentUser.requireMember();
        WorkRecord record = workRecordService.lock(subject);
        String key = member.tenantId() + "/" + UUID.randomUUID();
        Optional<String> thumbnailKey = file.thumbnail().map(bytes -> key + ".thumb");
        // The files are written first; when the transaction rolls back (or a write fails) they are removed again
        removeWhenRolledBack(key, thumbnailKey);
        fileStorage.save(key, file.content());
        file.thumbnail().ifPresent(bytes -> fileStorage.save(key + ".thumb", bytes));
        Attachment attachment = attachmentRepository.save(Attachment.upload(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                file,
                key,
                thumbnailKey,
                member.userId(),
                member.teamId()));
        attachmentRepository.flush();
        return response(
                attachmentQueries.find(attachment.getId()).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)),
                member);
    }

    /**
     * Stores a file the server made on a project (a drawn signature) like an upload by the member, who must be able
     * to open the project; returns the attachment's id. The project is locked again here, in the same order.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID storeGenerated(UUID projectId, String fileName, String contentType, byte[] content) {
        Subject subject = new Subject(Optional.empty(), Optional.empty(), Optional.of(projectId));
        return upload(subject, new UploadedFile(fileName, contentType, content, Optional.empty()))
                .id();
    }

    /**
     * Hides a file the server stored, when it is still there: nothing happens (and nothing throws, which would
     * mark the caller's transaction rollback-only) if somebody deleted it meanwhile. The caller decided who may.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void hideGenerated(UUID id) {
        CurrentMember member = currentUser.requireMember();
        attachmentRepository.findById(id).ifPresent(attachment -> {
            attachment.delete(clock.instant());
            attachmentRepository.flush();
            auditLogService.recordDelete(member.userId(), "attachments", id);
        });
    }

    /** The file itself; NOT_FOUND when the member may not open its record. */
    @Transactional(readOnly = true)
    Content content(UUID id) {
        Attachment attachment = findOpenable(id);
        return new Content(
                attachment.getFileName(),
                attachment.getContentType(),
                attachment.getSizeBytes(),
                fileStorage.open(attachment.getStorageKey()));
    }

    /** The small copy of a photo; NOT_FOUND for other files. */
    @Transactional(readOnly = true)
    Content thumbnail(UUID id) {
        Attachment attachment = findOpenable(id);
        String key = attachment.getThumbnailKey().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return new Content(attachment.getFileName(), "image/jpeg", -1, fileStorage.open(key));
    }

    /**
     * Replaces a photo with its edited copy (turned or cropped in the browser): a new file on the same records with
     * a new thumbnail, and the old one deleted (Attachment.replaceWith). Locks like an upload: the record the
     * member may open, then the attachment row through its version.
     */
    @Transactional
    AttachmentResponse replace(UUID id, int version, UploadedFile file) {
        CurrentMember member = currentUser.requireMember();
        Attachment original = findOpenable(id);
        if (!original.mayChange(member.userId(), member.admin())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        WorkRecord openable =
                workRecordService
                        .openRecords(original.getCustomerId(), original.getLeadId(), original.getProjectId())
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        workRecordService.lock(
                openable.leadId().isPresent()
                        ? new Subject(Optional.empty(), openable.leadId(), Optional.empty())
                        : openable.projectId().isPresent()
                                ? new Subject(Optional.empty(), Optional.empty(), openable.projectId())
                                : new Subject(Optional.of(openable.customerId()), Optional.empty(), Optional.empty()));
        original.checkVersion(version);
        String key = member.tenantId() + "/" + UUID.randomUUID();
        String thumbnailKey = key + ".thumb";
        Attachment replacement = original.replaceWith(file, key, thumbnailKey, clock.instant());
        removeWhenRolledBack(key, Optional.of(thumbnailKey));
        fileStorage.save(key, file.content());
        file.thumbnail().ifPresent(bytes -> fileStorage.save(thumbnailKey, bytes));
        attachmentRepository.save(replacement);
        // The old row's version guards against two edits of the same photo at once
        attachmentRepository.flush();
        auditLogService.recordDelete(member.userId(), "attachments", id);
        return response(
                attachmentQueries.find(replacement.getId()).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)),
                member);
    }

    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.requireMember();
        Attachment attachment = findOpenable(id);
        if (!attachment.mayChange(member.userId(), member.admin())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        attachment.delete(clock.instant());
        attachmentRepository.flush();
        auditLogService.recordDelete(member.userId(), "attachments", id);
    }

    /** NOT_FOUND unless the member may open the record the attachment belongs to. */
    private Attachment findOpenable(UUID id) {
        Attachment attachment =
                attachmentRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!workRecordService.mayOpen(attachment.getCustomerId(), attachment.getLeadId(), attachment.getProjectId())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        return attachment;
    }

    private void removeWhenRolledBack(String key, Optional<String> thumbnailKey) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                // Not on STATUS_UNKNOWN: the commit may have worked, and the row would point to nothing
                if (status == STATUS_ROLLED_BACK) {
                    fileStorage.delete(key);
                    thumbnailKey.ifPresent(fileStorage::delete);
                }
            }
        });
    }

    private static AttachmentResponse response(AttachmentRow row, CurrentMember member) {
        return new AttachmentResponse(
                row.id(),
                row.fileName(),
                row.contentType(),
                row.sizeBytes(),
                row.thumbnailKey() != null,
                row.customerId(),
                Optional.ofNullable(row.leadId()),
                Optional.ofNullable(row.projectId()),
                Optional.ofNullable(row.ownerName()).map(name -> new UploaderResponse(row.ownerId(), name)),
                row.ownerId().equals(member.userId()) || member.admin(),
                row.createdAt(),
                row.version());
    }
}
