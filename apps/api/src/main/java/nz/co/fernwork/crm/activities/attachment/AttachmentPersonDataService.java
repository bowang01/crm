package nz.co.fernwork.crm.activities.attachment;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The files of one person for a privacy request: lists them for the export and removes them, rows and
 * content, for the purge. Used only through activities.spi.ActivityPersonDataService, which checks that the
 * member is an admin. Plain SQL that also reaches deleted files, because their content stays on disk until
 * the purge (docs/domain-model.md, "Files and photos"); the tenant condition is always there.
 */
@Service
public class AttachmentPersonDataService {

    /** A file of the person: its name for the export and where its content is kept. */
    public record StoredFile(UUID id, String fileName, String storageKey) {}

    private static final Logger LOGGER = LoggerFactory.getLogger(AttachmentPersonDataService.class);

    private final JdbcClient jdbcClient;
    private final FileStorage fileStorage;
    private final CurrentUser currentUser;

    AttachmentPersonDataService(JdbcClient jdbcClient, FileStorage fileStorage, CurrentUser currentUser) {
        this.jdbcClient = jdbcClient;
        this.fileStorage = fileStorage;
        this.currentUser = currentUser;
    }

    /** The files on the customer and on its leads and projects (all carry the customer id), deleted ones too. */
    @Transactional(readOnly = true)
    public List<StoredFile> filesOf(UUID customerId) {
        UUID tenantId = currentUser.requireMember().tenantId();
        return jdbcClient
                .sql("""
                        select id, file_name, storage_key from attachments
                        where tenant_id = ? and customer_id = ? order by created_at, id
                        """)
                .params(tenantId, customerId)
                .query((rs, row) -> new StoredFile(
                        rs.getObject("id", UUID.class), rs.getString("file_name"), rs.getString("storage_key")))
                .list();
    }

    /** The content of a stored file; the caller closes it. */
    public InputStream open(String storageKey) {
        return fileStorage.open(storageKey);
    }

    /** Deletes the rows now and the content (with thumbnails) once the transaction has committed. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(UUID customerId) {
        UUID tenantId = currentUser.requireMember().tenantId();
        List<String> keys = new ArrayList<>();
        jdbcClient
                .sql("select storage_key, thumbnail_key from attachments where tenant_id = ? and customer_id = ?")
                .params(tenantId, customerId)
                .query((rs, row) -> {
                    keys.add(rs.getString("storage_key"));
                    if (rs.getString("thumbnail_key") != null) {
                        keys.add(rs.getString("thumbnail_key"));
                    }
                    return 0;
                })
                .list();
        jdbcClient
                .sql("delete from attachments where tenant_id = ? and customer_id = ?")
                .params(tenantId, customerId)
                .update();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                // One file that cannot be removed must not stop the others; keys hold no names
                for (String key : keys) {
                    try {
                        fileStorage.delete(key);
                    } catch (RuntimeException e) {
                        LOGGER.error("Could not remove the stored file {} after a purge", key);
                    }
                }
            }
        });
    }
}
