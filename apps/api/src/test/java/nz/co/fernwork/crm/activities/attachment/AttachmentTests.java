package nz.co.fernwork.crm.activities.attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class AttachmentTests {

    private static final Instant NOW = Instant.parse("2026-12-31T01:00:00Z");
    private static final UUID CUSTOMER = UUID.randomUUID();
    private static final UUID LEAD = UUID.randomUUID();
    private static final UUID PROJECT = UUID.randomUUID();
    private static final UUID UPLOADER = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();

    private static final UploadedFile PHOTO =
            new UploadedFile("site.png", "image/png", new byte[] {1, 2}, Optional.of(new byte[] {3}));
    private static final UploadedFile PDF =
            new UploadedFile("plan.pdf", "application/pdf", new byte[] {1, 2, 3}, Optional.empty());

    @Test
    void onlyTheUploaderOrAnAdminMayChangeAFile() {
        Attachment file = upload(PHOTO, Optional.of("key.thumb"));

        assertThat(file.mayChange(UPLOADER, false)).isTrue();
        assertThat(file.mayChange(UUID.randomUUID(), false)).isFalse();
        assertThat(file.mayChange(UUID.randomUUID(), true)).isTrue();
    }

    @Test
    void anEditedPhotoKeepsItsRecordsAndUploaderAndTheOldOneIsDeleted() {
        Attachment original = upload(PHOTO, Optional.of("key.thumb"));
        UploadedFile edited =
                new UploadedFile("site.png", "image/png", new byte[] {9, 9, 9, 9}, Optional.of(new byte[] {8}));

        Attachment replacement = original.replaceWith(edited, "new", "new.thumb", NOW);

        assertThat(replacement.getCustomerId()).isEqualTo(CUSTOMER);
        assertThat(replacement.getLeadId()).contains(LEAD);
        assertThat(replacement.getProjectId()).contains(PROJECT);
        assertThat(replacement.getOwnerId()).isEqualTo(UPLOADER);
        assertThat(replacement.getSizeBytes()).isEqualTo(4);
        assertThat(replacement.getStorageKey()).isEqualTo("new");
        assertThat(replacement.getThumbnailKey()).contains("new.thumb");
        assertThat(original.getDeletedAt()).contains(NOW);
    }

    @Test
    void onlyAPhotoIsReplacedAndOnlyByAPhoto() {
        Attachment pdf = upload(PDF, Optional.empty());
        assertThatThrownBy(() -> pdf.replaceWith(PHOTO, "new", "new.thumb", NOW))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.FILE_TYPE_NOT_ALLOWED));

        // A PDF has a thumbnail of its first page, but is no photo
        UploadedFile pdfWithThumbnail =
                new UploadedFile("plan.pdf", "application/pdf", new byte[] {1}, Optional.of(new byte[] {2}));
        Attachment drawnPdf = upload(pdfWithThumbnail, Optional.of("key.thumb"));
        assertThatThrownBy(() -> drawnPdf.replaceWith(PHOTO, "new", "new.thumb", NOW))
                .isInstanceOf(CrmException.class);

        Attachment photo = upload(PHOTO, Optional.of("key.thumb"));
        assertThatThrownBy(() -> photo.replaceWith(pdfWithThumbnail, "new", "new.thumb", NOW))
                .isInstanceOf(CrmException.class);
        assertThat(photo.getDeletedAt()).isEmpty();
    }

    private static Attachment upload(UploadedFile file, Optional<String> thumbnailKey) {
        return Attachment.upload(
                CUSTOMER,
                Optional.of(LEAD),
                Optional.of(PROJECT),
                file,
                "key",
                thumbnailKey,
                UPLOADER,
                Optional.of(TEAM));
    }
}
