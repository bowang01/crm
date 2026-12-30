package nz.co.fernwork.crm.activities.attachment;

import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.StoredFileService.CheckedFile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/** The file store and upload checks of this package, for activities.spi.StoredFileService (docs/adr/0018). */
@Component
public class StoredFiles {

    private final FileStorage fileStorage;

    StoredFiles(FileStorage fileStorage) {
        this.fileStorage = fileStorage;
    }

    public CheckedFile check(MultipartFile upload) {
        UploadedFile file = UploadedFile.read(upload);
        return new CheckedFile(file.fileName(), file.contentType(), file.content());
    }

    public Optional<CheckedFile> checkReceived(String fileName, byte[] content) {
        return UploadedFile.received(fileName, content)
                .map(file -> new CheckedFile(file.fileName(), file.contentType(), file.content()));
    }

    public String store(UUID tenantId, byte[] content) {
        String key = tenantId + "/" + UUID.randomUUID();
        fileStorage.save(key, content);
        return key;
    }

    /** Stores the content; it is removed again when the current transaction rolls back. */
    public String storeInTransaction(UUID tenantId, byte[] content) {
        String key = tenantId + "/" + UUID.randomUUID();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                // Not on STATUS_UNKNOWN: the commit may have worked, and the row would point to nothing
                if (status == STATUS_ROLLED_BACK) {
                    fileStorage.delete(key);
                }
            }
        });
        fileStorage.save(key, content);
        return key;
    }

    /** Removes the content once the current transaction has committed. */
    public void deleteAfterCommit(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                fileStorage.delete(key);
            }
        });
    }

    public InputStream open(String key) {
        return fileStorage.open(key);
    }

    public void delete(String key) {
        fileStorage.delete(key);
    }
}
