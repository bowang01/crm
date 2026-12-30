package nz.co.fernwork.crm.inbox.message;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import nz.co.fernwork.crm.activities.spi.StoredFileService.CheckedFile;
import nz.co.fernwork.crm.messaging.spi.MailFile;
import org.junit.jupiter.api.Test;

class ReceivedFilesTests {

    private static final int MB = 1024 * 1024;

    private static MailFile file(String name, int bytes) {
        return new MailFile(name, Optional.empty(), false, new byte[bytes]);
    }

    private static Optional<CheckedFile> allowed(String name, byte[] content) {
        return name.endsWith(".exe") ? Optional.empty() : Optional.of(new CheckedFile(name, "image/png", content));
    }

    @Test
    void aFileTheCheckRefusesIsANameOnly() {
        ReceivedFiles.Checked checked =
                ReceivedFiles.check(List.of(file("roof.png", 10), file("setup.exe", 10)), ReceivedFilesTests::allowed);

        assertThat(checked.kept()).extracting(kept -> kept.part().name()).containsExactly("roof.png");
        assertThat(checked.refused()).containsExactly("setup.exe");
    }

    @Test
    void filesOverTheTotalSizeAreNamesOnly() {
        ReceivedFiles.Checked checked = ReceivedFiles.check(
                List.of(file("a.png", 15 * MB), file("b.png", 15 * MB), file("c.png", 5 * MB)),
                ReceivedFilesTests::allowed);

        assertThat(checked.kept()).extracting(kept -> kept.part().name()).containsExactly("a.png", "c.png");
        assertThat(checked.refused()).containsExactly("b.png");
    }

    @Test
    void atMostTwentyFilesAreKept() {
        List<MailFile> files =
                IntStream.range(0, 22).mapToObj(i -> file(i + ".png", 1)).toList();

        ReceivedFiles.Checked checked = ReceivedFiles.check(files, ReceivedFilesTests::allowed);

        assertThat(checked.kept()).hasSize(20);
        assertThat(checked.refused()).containsExactly("20.png", "21.png");
    }
}
