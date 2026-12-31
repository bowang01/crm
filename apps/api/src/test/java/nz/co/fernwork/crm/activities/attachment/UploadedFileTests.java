package nz.co.fernwork.crm.activities.attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class UploadedFileTests {

    @Test
    void aWideTransparentPngGetsAJpegThumbnailOfAtMost640Pixels() throws IOException {
        UploadedFile file = UploadedFile.read(upload("site.PNG", png(2000, 1000)));

        assertThat(file.fileName()).isEqualTo("site.PNG");
        assertThat(file.contentType()).isEqualTo("image/png");
        BufferedImage thumbnail =
                ImageIO.read(new ByteArrayInputStream(file.thumbnail().orElseThrow()));
        assertThat(thumbnail.getWidth()).isEqualTo(640);
        assertThat(thumbnail.getHeight()).isEqualTo(320);
    }

    @Test
    void aSmallPhotoIsNotEnlarged() throws IOException {
        UploadedFile file = UploadedFile.read(upload("small.png", png(100, 50)));

        BufferedImage thumbnail =
                ImageIO.read(new ByteArrayInputStream(file.thumbnail().orElseThrow()));
        assertThat(thumbnail.getWidth()).isEqualTo(100);
        assertThat(thumbnail.getHeight()).isEqualTo(50);
    }

    @Test
    void otherFilesAreKeptAsTheyAreWithTheTypeOfTheirExtension() {
        byte[] pdf = "%PDF-1.7 content".getBytes();

        UploadedFile file = UploadedFile.read(upload("Quote.pdf", pdf));

        assertThat(file.contentType()).isEqualTo("application/pdf");
        // A PDF that cannot be drawn is still kept, without a thumbnail
        assertThat(file.thumbnail()).isEmpty();
        assertThat(file.content()).isEqualTo(pdf);
        byte[] heic = "\0\0\0\u0018ftypheic".getBytes();
        assertThat(UploadedFile.read(upload("plan.heic", heic)).thumbnail()).isEmpty();
    }

    @Test
    void aPdfGetsAThumbnailOfItsFirstPageAtMost640PixelsHigh() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(PDRectangle.A4));
            document.addPage(new PDPage(PDRectangle.A4));
            document.save(out);
        }

        UploadedFile file = UploadedFile.read(upload("plan.pdf", out.toByteArray()));

        BufferedImage thumbnail =
                ImageIO.read(new ByteArrayInputStream(file.thumbnail().orElseThrow()));
        assertThat(thumbnail.getHeight()).isEqualTo(640);
        assertThat(thumbnail.getWidth()).isBetween(450, 455);
    }

    @Test
    void theNameIsReducedToItsLastPartWithoutControlCharacters() {
        assertThat(UploadedFile.cleanName("..\\..\\evil/../notes\u0000.txt")).isEqualTo("notes.txt");
        assertThat(UploadedFile.cleanName("  report.pdf  ")).isEqualTo("report.pdf");
        // A right-to-left override could fake an extension
        assertThat(UploadedFile.cleanName("invoice\u202Efdp.exe")).isEqualTo("invoicefdp.exe");
        assertThatThrownBy(() -> UploadedFile.cleanName("folder/")).isInstanceOf(CrmException.class);
        assertThatThrownBy(() -> UploadedFile.cleanName(null)).isInstanceOf(CrmException.class);
        assertThatThrownBy(() -> UploadedFile.cleanName("a".repeat(297) + ".pdf"))
                .isInstanceOf(CrmException.class);
    }

    @Test
    void typesThatCouldRunScriptsOrAreNotOnTheListAreRefused() {
        for (String name : new String[] {"logo.svg", "page.html", "run.exe", "noextension", "archive.zip", ".png"}) {
            assertCode(() -> UploadedFile.read(upload(name, new byte[] {1})), ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }
    }

    @Test
    void aFileThatIsNotWhatItsExtensionSaysIsRefused() {
        assertCode(() -> UploadedFile.read(upload("fake.png", "<html>".getBytes())), ErrorCode.FILE_TYPE_NOT_ALLOWED);
        assertCode(() -> UploadedFile.read(upload("fake.jpg", new byte[] {1, 2, 3})), ErrorCode.FILE_TYPE_NOT_ALLOWED);
        assertCode(() -> UploadedFile.read(upload("fake.pdf", "hello".getBytes())), ErrorCode.FILE_TYPE_NOT_ALLOWED);
    }

    @Test
    void officeWebpAndHeicFilesMustStartLikeTheirFormat() {
        assertThat(UploadedFile.read(upload("a.docx", "PK\u0003\u0004x".getBytes()))
                        .contentType())
                .contains("wordprocessingml");
        byte[] legacy = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, 1};
        assertThat(UploadedFile.read(upload("a.xls", legacy)).contentType()).isEqualTo("application/vnd.ms-excel");
        assertThat(UploadedFile.read(upload("a.webp", "RIFF....WEBPVP8 ".getBytes()))
                        .contentType())
                .isEqualTo("image/webp");
        for (String name : new String[] {"a.docx", "a.xlsx", "a.pptx", "a.doc", "a.xls", "a.ppt", "a.webp", "a.heic"}) {
            assertCode(() -> UploadedFile.read(upload(name, "just text".getBytes())), ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }
        // Text and CSV have no fixed start
        assertThat(UploadedFile.read(upload("a.csv", "a,b".getBytes())).contentType())
                .isEqualTo("text/csv");
    }

    @Test
    void aPictureOfMoreThan50MillionPixelsIsRefusedBeforeItIsDecoded() throws IOException {
        BufferedImage huge = new BufferedImage(8000, 8000, BufferedImage.TYPE_BYTE_BINARY);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(huge, "png", out);

        assertCode(() -> UploadedFile.read(upload("huge.png", out.toByteArray())), ErrorCode.FILE_TOO_LARGE);
    }

    @Test
    void aBigPhotoIsStillScaledToTheThumbnailSize() throws IOException {
        UploadedFile file = UploadedFile.read(upload("big.png", png(5000, 2500)));

        BufferedImage thumbnail =
                ImageIO.read(new ByteArrayInputStream(file.thumbnail().orElseThrow()));
        assertThat(thumbnail.getWidth()).isEqualTo(640);
        assertThat(thumbnail.getHeight()).isEqualTo(320);
    }

    @Test
    void anEmptyOrTooBigFileIsRefused() {
        assertCode(() -> UploadedFile.read(upload("empty.pdf", new byte[0])), ErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> UploadedFile.read(upload("big.pdf", new byte[(int) UploadedFile.MAX_BYTES + 1])),
                ErrorCode.FILE_TOO_LARGE);
    }

    @Test
    void aReceivedFileIsKeptOnlyWhenItPassesTheSameChecks() throws IOException {
        assertThat(UploadedFile.received("roof.png", png(40, 20))).hasValueSatisfying(file -> {
            assertThat(file.contentType()).isEqualTo("image/png");
            assertThat(file.thumbnail()).isEmpty();
        });
        assertThat(UploadedFile.received("fake.jpg", new byte[] {1, 2, 3})).isEmpty();
        assertThat(UploadedFile.received("setup.exe", new byte[] {1})).isEmpty();
        assertThat(UploadedFile.received("empty.pdf", new byte[0])).isEmpty();
    }

    private static void assertCode(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    private static MockMultipartFile upload(String name, byte[] content) {
        return new MockMultipartFile("file", name, "application/octet-stream", content);
    }

    static byte[] png(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
