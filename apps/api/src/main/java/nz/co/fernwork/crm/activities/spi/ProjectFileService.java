package nz.co.fernwork.crm.activities.spi;

import java.util.UUID;
import nz.co.fernwork.crm.activities.activity.ActivityService;
import nz.co.fernwork.crm.activities.attachment.AttachmentService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the delivery module needs from activities for a signed checklist (docs/adr/0010-delivery-wrap-up.md): keep the
 * drawn signature as a file of the project, hide it again when the checklist is opened, and write a note on the
 * project. The caller has locked the project; the file rules of ADR 0005 apply.
 */
@Service
public class ProjectFileService {

    private final AttachmentService attachmentService;
    private final ActivityService activityService;

    ProjectFileService(AttachmentService attachmentService, ActivityService activityService) {
        this.attachmentService = attachmentService;
        this.activityService = activityService;
    }

    /** Stores a PNG made by the server on the project; returns the attachment's id. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID savePng(UUID projectId, String fileName, byte[] content) {
        return attachmentService.storeGenerated(projectId, fileName, "image/png", content);
    }

    /** Hides the file; nothing happens when it was deleted already. The caller decides who may. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void remove(UUID attachmentId) {
        attachmentService.hideGenerated(attachmentId);
    }

    /** A NOTE activity on the record, by the signed-in member. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordNote(WorkRecord record, String content) {
        activityService.recordNote(record, content);
    }
}
