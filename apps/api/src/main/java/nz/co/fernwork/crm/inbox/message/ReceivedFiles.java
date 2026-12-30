package nz.co.fernwork.crm.inbox.message;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import nz.co.fernwork.crm.activities.spi.StoredFileService;
import nz.co.fernwork.crm.activities.spi.StoredFileService.CheckedFile;
import nz.co.fernwork.crm.messaging.spi.MailFile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which files of a received mail are kept (docs/adr/0019): those ADR 0005 allows, at most 20 and 25 MB together.
 * The others are kept as names only. Checked before the mail's transaction, so no database connection waits while
 * pictures are decoded; stored inside it, so a rolled-back mail leaves no file behind.
 */
@Component
class ReceivedFiles {

    static final int MAX_FILES = 20;
    static final long MAX_BYTES = 25L * 1024 * 1024;

    /** A file that passed the checks, with what the mail said about it. */
    record Kept(MailFile part, CheckedFile file) {}

    /** The files kept and the names of those that were not. */
    record Checked(List<Kept> kept, List<String> refused) {

        static Checked none() {
            return new Checked(List.of(), List.of());
        }
    }

    private final StoredFileService storedFileService;
    private final InboxAttachmentRepository attachmentRepository;

    ReceivedFiles(StoredFileService storedFileService, InboxAttachmentRepository attachmentRepository) {
        this.storedFileService = storedFileService;
        this.attachmentRepository = attachmentRepository;
    }

    Checked check(List<MailFile> files) {
        return check(files, storedFileService::checkReceived);
    }

    /** The limits, in the order the files came: a file over them, or one the check refuses, is a name only. */
    static Checked check(List<MailFile> files, BiFunction<String, byte[], Optional<CheckedFile>> checker) {
        List<Kept> kept = new ArrayList<>();
        List<String> refused = new ArrayList<>();
        long total = 0;
        for (MailFile part : files) {
            long size = part.content().length;
            Optional<CheckedFile> checked = kept.size() < MAX_FILES && total + size <= MAX_BYTES
                    ? checker.apply(part.name(), part.content())
                    : Optional.empty();
            if (checked.isPresent()) {
                kept.add(new Kept(part, checked.get()));
                total += size;
            } else {
                refused.add(part.name());
            }
        }
        return new Checked(List.copyOf(kept), List.copyOf(refused));
    }

    /** Stores the kept files of a message that was just saved, in its transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    void store(UUID tenantId, UUID messageId, List<Kept> kept) {
        for (Kept file : kept) {
            String key =
                    storedFileService.storeInTransaction(tenantId, file.file().content());
            attachmentRepository.save(InboxAttachment.of(
                    messageId,
                    file.file().fileName(),
                    file.file().contentType(),
                    file.file().content().length,
                    key,
                    file.part().contentId(),
                    file.part().inline()));
        }
        if (!kept.isEmpty()) {
            attachmentRepository.flush();
        }
    }
}
