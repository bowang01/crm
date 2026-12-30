package nz.co.fernwork.crm.activities.spi;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.attachment.StoredFiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * The file store of ADR 0005 and its upload checks, for files other modules keep: email attachments and
 * signature pictures (docs/adr/0018). Writing and removing are not part of a database transaction; the caller
 * removes a file it stored when its own row could not be saved.
 */
@Service
public class StoredFileService {

    private final StoredFiles storedFiles;

    StoredFileService(StoredFiles storedFiles) {
        this.storedFiles = storedFiles;
    }

    /** An upload that passed the checks: its cleaned name, type and content. */
    public record CheckedFile(String fileName, String contentType, byte[] content) {}

    /**
     * The checks of ADR 0005: an allowed type whose content looks like it, at most 20 MB. FILE_TYPE_NOT_ALLOWED
     * or FILE_TOO_LARGE otherwise.
     */
    public CheckedFile check(MultipartFile upload) {
        return storedFiles.check(upload);
    }

    /**
     * A file of a received mail with the same checks as an upload (docs/adr/0019); empty when its type is not
     * allowed, its content does not look like that type, or it is above 20 MB.
     */
    public Optional<CheckedFile> checkReceived(String fileName, byte[] content) {
        return storedFiles.checkReceived(fileName, content);
    }

    /** Stores the content under a new key of the tenant and returns the key. */
    public String store(UUID tenantId, byte[] content) {
        return storedFiles.store(tenantId, content);
    }

    /** Stores the content in the current transaction: it is removed again when the transaction rolls back. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String storeInTransaction(UUID tenantId, byte[] content) {
        return storedFiles.storeInTransaction(tenantId, content);
    }

    /** Removes the content once the current transaction has committed (the row is soft-deleted with it). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAfterCommit(String key) {
        storedFiles.deleteAfterCommit(key);
    }

    /** The content to read; the caller closes it. */
    public InputStream open(String key) {
        return storedFiles.open(key);
    }

    /** The whole content, for files small enough to hold in memory (email parts). */
    public byte[] read(String key) {
        try (InputStream in = storedFiles.open(key)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Removes the content; nothing happens when it is not there. */
    public void delete(String key) {
        storedFiles.delete(key);
    }
}
