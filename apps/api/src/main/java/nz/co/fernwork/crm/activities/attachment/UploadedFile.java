package nz.co.fernwork.crm.activities.attachment;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.web.multipart.MultipartFile;

/**
 * A file the member sends, checked and ready to store (docs/adr/0005-file-storage.md): a clean name, a type
 * taken from the extension (never from what the browser claims), and for photos and PDFs a thumbnail. Made before
 * the transaction, so decoding a big photo holds no lock.
 */
record UploadedFile(String fileName, String contentType, byte[] content, Optional<byte[]> thumbnail) {

    static final long MAX_BYTES = 20L * 1024 * 1024;
    static final int THUMBNAIL_SIZE = 640;
    private static final int MAX_FILE_NAME = 300;
    private static final long MAX_PIXELS = 50_000_000L;
    private static final long PDF_MEMORY = 64L * 1024 * 1024;

    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("png", "image/png"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("heic", "image/heic"),
            Map.entry("pdf", "application/pdf"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("ppt", "application/vnd.ms-powerpoint"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("txt", "text/plain"),
            Map.entry("csv", "text/csv"));

    /** The photo types the JDK can decode; they get a thumbnail. */
    private static final Set<String> PHOTOS = Set.of("jpg", "jpeg", "png", "gif");

    static UploadedFile read(MultipartFile upload) {
        if (upload.isEmpty()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The file is empty");
        }
        if (upload.getSize() > MAX_BYTES) {
            throw new CrmException(ErrorCode.FILE_TOO_LARGE);
        }
        String name = cleanName(upload.getOriginalFilename());
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String type = name.contains(".") ? TYPES.get(extension) : null;
        if (type == null) {
            throw new CrmException(ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }
        byte[] content;
        try {
            content = upload.getBytes();
        } catch (IOException e) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The file could not be read");
        }
        if (!looksLike(extension, content)) {
            throw new CrmException(ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }
        Optional<byte[]> thumbnail = PHOTOS.contains(extension)
                ? Optional.of(thumbnailOf(content))
                : extension.equals("pdf") ? pdfThumbnailOf(content) : Optional.empty();
        return new UploadedFile(name, type, content, thumbnail);
    }

    /**
     * A file of a received mail (docs/adr/0019): the checks of an upload (allowed type, content that looks like
     * it, at most 20 MB), without a thumbnail. Empty when it does not pass; the mail keeps only its name then.
     */
    static Optional<UploadedFile> received(String fileName, byte[] content) {
        try {
            String name = cleanName(fileName);
            String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            String type = name.contains(".") ? TYPES.get(extension) : null;
            if (type == null || content.length == 0 || content.length > MAX_BYTES || !looksLike(extension, content)) {
                return Optional.empty();
            }
            if (PHOTOS.contains(extension)) {
                // Decoding is the format check of a photo; the thumbnail itself is not needed
                thumbnailOf(content);
            }
            return Optional.of(new UploadedFile(name, type, content, Optional.empty()));
        } catch (CrmException e) {
            return Optional.empty();
        }
    }

    /** The last part of the name the browser sent, without path, control characters or surrounding spaces. */
    static String cleanName(String original) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[\\p{Cntrl}\\p{Cf}]", "").strip();
        if (name.isEmpty() || name.length() > MAX_FILE_NAME) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The file name is missing or too long");
        }
        return name;
    }

    /** The first bytes of the formats that have a fixed start; text, CSV and the photos checked by decoding pass. */
    private static boolean looksLike(String extension, byte[] c) {
        return switch (extension) {
            case "pdf" -> startsWith(c, 0, "%PDF-");
            case "docx", "xlsx", "pptx" -> startsWith(c, 0, "PK");
            case "doc", "xls", "ppt" ->
                c.length >= 4
                        && (c[0] & 0xFF) == 0xD0
                        && (c[1] & 0xFF) == 0xCF
                        && (c[2] & 0xFF) == 0x11
                        && (c[3] & 0xFF) == 0xE0;
            case "webp" -> startsWith(c, 0, "RIFF") && startsWith(c, 8, "WEBP");
            case "heic" -> startsWith(c, 4, "ftyp");
            default -> true;
        };
    }

    private static boolean startsWith(byte[] content, int offset, String text) {
        byte[] expected = text.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        if (content.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (content[offset + i] != expected[i]) {
                return false;
            }
        }
        return true;
    }

    /** A JPEG of at most THUMBNAIL_SIZE on the long side; FILE_TYPE_NOT_ALLOWED when the file is no picture. */
    private static byte[] thumbnailOf(byte[] content) {
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new CrmException(ErrorCode.FILE_TYPE_NOT_ALLOWED);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                // The size is known from the header, before a huge picture is decoded into memory
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
                    throw new CrmException(ErrorCode.FILE_TOO_LARGE);
                }
                // Read every n-th pixel of a big picture, so a 50 megapixel photo is not decoded in full
                int step = Math.max(1, Math.max(reader.getWidth(0), reader.getHeight(0)) / (2 * THUMBNAIL_SIZE));
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                return scaledJpeg(reader.read(0, param));
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof CrmException crm) {
                throw crm;
            }
            throw new CrmException(ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }
    }

    /**
     * A JPEG of the first page, at most THUMBNAIL_SIZE on the long side, drawn by PDFBox (docs/adr/0021). Empty when
     * the PDF cannot be drawn (locked, broken or too big to parse): it is still stored, it only shows as a file.
     * The parser keeps at most PDF_MEMORY bytes of streams in memory and writes nothing to disk.
     */
    static Optional<byte[]> pdfThumbnailOf(byte[] content) {
        try (PDDocument document = Loader.loadPDF(
                content, "", null, null, MemoryUsageSetting.setupMainMemoryOnly(PDF_MEMORY).streamCache)) {
            if (document.isEncrypted() || document.getNumberOfPages() == 0) {
                return Optional.empty();
            }
            PDRectangle box = document.getPage(0).getCropBox();
            float longSide = Math.max(box.getWidth(), box.getHeight());
            if (longSide <= 0) {
                return Optional.empty();
            }
            float scale = THUMBNAIL_SIZE / longSide;
            return Optional.of(scaledJpeg(new PDFRenderer(document).renderImage(0, scale, ImageType.RGB)));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static byte[] scaledJpeg(BufferedImage source) throws IOException {
        double scale = Math.min(1.0, (double) THUMBNAIL_SIZE / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        // JPEG has no transparency: draw on white
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(target, "jpg", out)) {
            throw new IOException("No JPEG writer");
        }
        return out.toByteArray();
    }
}
