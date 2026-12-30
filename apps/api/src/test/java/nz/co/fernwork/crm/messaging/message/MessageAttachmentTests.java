package nz.co.fernwork.crm.messaging.message;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class MessageAttachmentTests {

    private static final UUID ME = UUID.randomUUID();
    private static final long MB = 1024L * 1024;

    private static MessageAttachment file(UUID owner, long size) {
        MessageAttachment file =
                MessageAttachment.upload("a.pdf", "application/pdf", size, "t/key", owner, Optional.empty());
        ReflectionTestUtils.setField(file, "id", UUID.randomUUID());
        return file;
    }

    private static List<UUID> ids(List<MessageAttachment> files) {
        return files.stream().map(MessageAttachment::getId).toList();
    }

    @Test
    void theSenderMayChooseUpToTenOwnUnsentFilesOfTenMegabytesTogether() {
        List<MessageAttachment> files = List.of(file(ME, 5 * MB), file(ME, 5 * MB));

        assertThatCode(() -> MessageAttachment.checkChosen(ids(files), files, ME))
                .doesNotThrowAnyException();
        List<MessageAttachment> eleven =
                IntStream.range(0, 11).mapToObj(i -> file(ME, 1)).toList();
        assertCode(() -> MessageAttachment.checkChosen(ids(eleven), eleven, ME), ErrorCode.VALIDATION_FAILED);
        List<MessageAttachment> tooBig = List.of(file(ME, 6 * MB), file(ME, 5 * MB));
        assertCode(() -> MessageAttachment.checkChosen(ids(tooBig), tooBig, ME), ErrorCode.FILE_TOO_LARGE);
        assertCode(
                () -> MessageAttachment.upload("a", "t", 11 * MB, "k", ME, Optional.empty()), ErrorCode.FILE_TOO_LARGE);
    }

    @Test
    void aColleaguesSentOrMissingFileIsNotFound() {
        MessageAttachment colleagues = file(UUID.randomUUID(), 1);
        assertCode(
                () -> MessageAttachment.checkChosen(ids(List.of(colleagues)), List.of(colleagues), ME),
                ErrorCode.NOT_FOUND);
        MessageAttachment sent = file(ME, 1);
        sent.attachTo(UUID.randomUUID());
        assertCode(() -> MessageAttachment.checkChosen(ids(List.of(sent)), List.of(sent), ME), ErrorCode.NOT_FOUND);
        assertCode(
                () -> MessageAttachment.checkChosen(List.of(UUID.randomUUID()), Collections.emptyList(), ME),
                ErrorCode.NOT_FOUND);
        MessageAttachment twice = file(ME, 1);
        assertCode(
                () -> MessageAttachment.checkChosen(List.of(twice.getId(), twice.getId()), List.of(twice), ME),
                ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void aSentFileStaysWithItsMessage() {
        MessageAttachment file = file(ME, 1);
        file.attachTo(UUID.randomUUID());

        assertCode(() -> file.attachTo(UUID.randomUUID()), ErrorCode.CONFLICT);
        assertCode(() -> file.remove(Instant.now()), ErrorCode.CONFLICT);
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class,
                        e -> org.assertj.core.api.Assertions.assertThat(e.code())
                                .isEqualTo(code));
    }
}
