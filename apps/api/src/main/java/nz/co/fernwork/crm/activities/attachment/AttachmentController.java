package nz.co.fernwork.crm.activities.attachment;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.attachment.AttachmentService.Content;
import nz.co.fernwork.crm.activities.attachment.dto.AttachmentResponse;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Files and photos on customers, leads and projects the member may open. */
@RestController
@RequestMapping("/api/v1/attachments")
class AttachmentController {

    private final AttachmentService attachmentService;

    AttachmentController(AttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    /** The attachments of one customer (those on no lead or project), lead or project; give exactly one id. */
    @GetMapping
    PageResponse<AttachmentResponse> listAttachments(
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return attachmentService.list(new Subject(customerId, leadId, projectId), new PageParams(page, pageSize));
    }

    /**
     * Adds one file (up to 20 MB, of an allowed type) to exactly one of a customer, a lead and a project. Send
     * the ids as form fields next to the part "file".
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AttachmentResponse uploadAttachment(
            @RequestPart("file") MultipartFile file,
            @RequestParam Optional<UUID> customerId,
            @RequestParam Optional<UUID> leadId,
            @RequestParam Optional<UUID> projectId) {
        Subject subject = new Subject(customerId, leadId, projectId);
        return attachmentService.upload(subject, UploadedFile.read(file));
    }

    /** The file itself, always as a download. */
    @GetMapping("/{id}/content")
    ResponseEntity<InputStreamResource> downloadAttachment(@PathVariable UUID id) {
        Content content = attachmentService.content(id);
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(content.fileName(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .contentType(MediaType.parseMediaType(content.contentType()))
                .contentLength(content.sizeBytes())
                .body(new InputStreamResource(content.stream()));
    }

    /** The small copy of a photo (JPEG), to show in the page. */
    @GetMapping("/{id}/thumbnail")
    ResponseEntity<InputStreamResource> showThumbnail(@PathVariable UUID id) {
        Content content = attachmentService.thumbnail(id);
        return ResponseEntity.ok()
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
                .contentType(MediaType.IMAGE_JPEG)
                .body(new InputStreamResource(content.stream()));
    }

    /**
     * Replaces a photo (JPG, PNG or GIF) with its edited copy, sent as the part "file" with the version the edit
     * started from. The answer is the new file; the old one is deleted. Only whoever uploaded it, or an admin.
     */
    @PostMapping(path = "/{id}/replace", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    AttachmentResponse replaceAttachment(
            @PathVariable UUID id, @RequestPart("file") MultipartFile file, @RequestParam @Min(0) int version) {
        return attachmentService.replace(id, version, UploadedFile.read(file));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAttachment(@PathVariable UUID id) {
        attachmentService.delete(id);
    }
}
