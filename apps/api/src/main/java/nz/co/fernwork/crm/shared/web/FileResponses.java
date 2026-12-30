package nz.co.fernwork.crm.shared.web;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Stored files as answers (docs/adr/0005, docs/adr/0019): a download by default; a picture or a PDF may be shown
 * in the browser when asked for. The type is never guessed by the browser (nosniff), and a download or a picture
 * gets a policy that lets nothing run.
 */
public final class FileResponses {

    private FileResponses() {}

    /** Whether the type may be shown in the browser: a picture, or a PDF that passed the format check. */
    public static boolean previewable(String contentType) {
        return contentType.startsWith("image/") || contentType.equals("application/pdf");
    }

    public static ResponseEntity<InputStreamResource> file(
            String fileName, String contentType, long sizeBytes, InputStream stream, boolean inline) {
        boolean shown = inline && previewable(contentType);
        ContentDisposition disposition = (shown ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(fileName, StandardCharsets.UTF_8)
                .build();
        ResponseEntity.BodyBuilder answer = ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=300");
        // The browser's PDF viewer does not open under a sandbox; a picture or a download needs nothing to run
        if (!(shown && contentType.equals("application/pdf"))) {
            answer.header("Content-Security-Policy", "default-src 'none'; sandbox");
        }
        return answer.contentType(MediaType.parseMediaType(contentType))
                .contentLength(sizeBytes)
                .body(new InputStreamResource(stream));
    }
}
