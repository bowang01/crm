package nz.co.fernwork.crm.activities.attachment;

import java.io.InputStream;

/**
 * Where the content of attachments is kept (docs/adr/0005-file-storage.md). A key is
 * {@code <tenant id>/<random id>}, never a name the user gave.
 */
interface FileStorage {

    /** Writes the content; fails when the key is already used. */
    void save(String key, byte[] content);

    /** The content to read; the caller closes it. */
    InputStream open(String key);

    /** Removes the content; nothing happens when it is not there. */
    void delete(String key);
}
