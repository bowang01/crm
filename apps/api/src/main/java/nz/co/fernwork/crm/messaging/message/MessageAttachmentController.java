package nz.co.fernwork.crm.messaging.message;

import java.util.UUID;
import nz.co.fernwork.crm.messaging.message.MessageAttachmentService.Content;
import nz.co.fernwork.crm.messaging.message.dto.MessageAttachmentResponse;
import nz.co.fernwork.crm.shared.web.FileResponses;
import org.springframework.core.io.InputStreamResource;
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

/** Files for an email: upload before sending, then send their ids with the email (docs/adr/0018). */
@RestController
@RequestMapping("/api/v1/messages/attachments")
class MessageAttachmentController {

    private final MessageAttachmentService attachmentService;

    MessageAttachmentController(MessageAttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    /**
     * Uploads one file (an allowed type of ADR 0005, at most 10 MB) as the part "file". An upload not sent
     * within a day is removed.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    MessageAttachmentResponse uploadMessageAttachment(@RequestPart("file") MultipartFile file) {
        return attachmentService.upload(file);
    }

    /** Removes an own upload that is not sent yet. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMessageAttachment(@PathVariable UUID id) {
        attachmentService.remove(id);
    }

    /** The file itself: a download, or with inline=true a picture or PDF shown in the browser (docs/adr/0019). */
    @GetMapping("/{id}/content")
    ResponseEntity<InputStreamResource> downloadMessageAttachment(
            @PathVariable UUID id, @RequestParam(defaultValue = "false") boolean inline) {
        Content content = attachmentService.content(id);
        return FileResponses.file(
                content.fileName(), content.contentType(), content.sizeBytes(), content.stream(), inline);
    }
}
