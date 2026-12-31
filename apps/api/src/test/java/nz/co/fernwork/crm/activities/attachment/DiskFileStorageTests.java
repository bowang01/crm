package nz.co.fernwork.crm.activities.attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DiskFileStorageTests {

    @TempDir
    Path root;

    @Test
    void aFileIsSavedReadAndRemoved() throws IOException {
        DiskFileStorage storage = new DiskFileStorage(root.toString());
        String key = UUID.randomUUID() + "/" + UUID.randomUUID();

        storage.save(key, "hello".getBytes());

        try (var in = storage.open(key)) {
            assertThat(in.readAllBytes()).isEqualTo("hello".getBytes());
        }
        assertThatThrownBy(() -> storage.save(key, "again".getBytes())).isInstanceOf(RuntimeException.class);
        storage.delete(key);
        assertThat(Files.exists(root.resolve(key))).isFalse();
        storage.delete(key);
        assertThatThrownBy(() -> storage.open(key)).isInstanceOf(CrmException.class);
    }

    @Test
    void aKeyOutsideTheRootIsRefused() {
        DiskFileStorage storage = new DiskFileStorage(root.resolve("files").toString());

        for (String key : new String[] {"../outside", "a/../../outside", "..", ""}) {
            assertThatThrownBy(() -> storage.save(key, new byte[] {1})).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(Files.exists(root.resolve("outside"))).isFalse();
    }
}
