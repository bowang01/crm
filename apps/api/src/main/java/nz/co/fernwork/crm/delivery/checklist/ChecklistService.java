package nz.co.fernwork.crm.delivery.checklist;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.ProjectFileService;
import nz.co.fernwork.crm.delivery.checklist.dto.ChecklistResponse;
import nz.co.fernwork.crm.delivery.checklist.dto.ChecklistResponse.ChecklistItemResponse;
import nz.co.fernwork.crm.delivery.checklist.dto.ChecklistResponse.SignOffResponse;
import nz.co.fernwork.crm.delivery.checklist.dto.ReopenChecklistRequest;
import nz.co.fernwork.crm.delivery.checklist.dto.SaveChecklistRequest;
import nz.co.fernwork.crm.delivery.checklist.dto.SaveChecklistRequest.ChecklistItemRequest;
import nz.co.fernwork.crm.delivery.checklist.dto.SignChecklistRequest;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.settings.spi.ChecklistSettingsService;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The checklist of a project and the customer's sign-off (docs/domain-model.md, "Checklist and sign-off"; ADR 0010).
 * It follows its project: whoever may open the project reads and changes it. Writing locks the customer, the project
 * (WorkRecordService.lock), then the checklist. The signature is a file of the project. The signer's name is never
 * logged.
 */
@Service
public class ChecklistService {

    private final ChecklistRepository checklistRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final WorkRecordService workRecordService;
    private final ChecklistSettingsService checklistSettingsService;
    private final ProjectFileService projectFileService;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;

    ChecklistService(
            ChecklistRepository checklistRepository,
            ChecklistItemRepository checklistItemRepository,
            WorkRecordService workRecordService,
            ChecklistSettingsService checklistSettingsService,
            ProjectFileService projectFileService,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock) {
        this.checklistRepository = checklistRepository;
        this.checklistItemRepository = checklistItemRepository;
        this.workRecordService = workRecordService;
        this.checklistSettingsService = checklistSettingsService;
        this.projectFileService = projectFileService;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** NOT_FOUND unless the member may open the project. Without a saved checklist, the default items. */
    @Transactional(readOnly = true)
    public ChecklistResponse get(UUID projectId) {
        CurrentMember member = currentUser.requireMember();
        workRecordService.open(subject(projectId));
        return checklistRepository
                .findByProject(projectId)
                .map(checklist -> response(checklist, member))
                .orElseGet(this::unsaved);
    }

    /** Saves the whole list. CONFLICT when signed; CONCURRENCY_CONFLICT on an old version. */
    @Transactional
    public ChecklistResponse save(UUID projectId, SaveChecklistRequest request) {
        CurrentMember member = currentUser.requireMember();
        workRecordService.lock(subject(projectId));
        Optional<ProjectChecklist> found = checklistRepository.findAndLockByProject(projectId);
        ProjectChecklist checklist;
        if (found.isPresent()) {
            checklist = found.get();
            checklist.checkVersion(request.version());
        } else {
            if (request.version() != 0) {
                throw new CrmException(ErrorCode.CONCURRENCY_CONFLICT);
            }
            checklist = checklistRepository.save(ProjectChecklist.start(projectId, clock.instant()));
            checklistRepository.flush();
        }
        checklist.itemsSaved(clock.instant());
        replaceItems(checklist, request.items());
        checklistRepository.flush();
        return response(checklist, member);
    }

    /**
     * The customer signs on the member's device. At least one check, all ticked; the drawing is kept as a file of the
     * project and a note is written on it. Goes to the audit log.
     */
    @Transactional
    public ChecklistResponse sign(UUID projectId, SignChecklistRequest request) {
        CurrentMember member = currentUser.requireMember();
        byte[] png = SignaturePng.decode(request.signaturePng());
        String name = request.signerName().strip();
        WorkRecord record = workRecordService.lock(subject(projectId));
        ProjectChecklist checklist = checklistRepository
                .findAndLockByProject(projectId)
                .orElseThrow(() -> new CrmException(ErrorCode.CONFLICT, "The checklist has no checks to sign"));
        checklist.checkVersion(request.version());
        List<ChecklistItem> items = checklistItemRepository.findByChecklist(checklist.getId());
        boolean allDone = !items.isEmpty() && items.stream().allMatch(ChecklistItem::isDone);
        UUID file = projectFileService.savePng(projectId, "Customer signature.png", png);
        checklist.sign(allDone, name, member.userId(), file, clock.instant());
        projectFileService.recordNote(record, "Checklist signed off by " + name);
        auditLogService.recordChecklist(member.userId(), true, projectId);
        checklistRepository.flush();
        return response(checklist, member);
    }

    /** Takes the sign-off back: only who collected it, or an admin. The signature file is hidden. */
    @Transactional
    public ChecklistResponse reopen(UUID projectId, ReopenChecklistRequest request) {
        CurrentMember member = currentUser.requireMember();
        workRecordService.lock(subject(projectId));
        ProjectChecklist checklist = checklistRepository
                .findAndLockByProject(projectId)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        checklist.checkVersion(request.version());
        UUID file = checklist.reopen(member.userId(), member.admin());
        projectFileService.remove(file);
        auditLogService.recordChecklist(member.userId(), false, projectId);
        checklistRepository.flush();
        return response(checklist, member);
    }

    private void replaceItems(ProjectChecklist checklist, List<ChecklistItemRequest> wanted) {
        List<ChecklistItem> existing = checklistItemRepository.findByChecklist(checklist.getId());
        for (int i = 0; i < wanted.size(); i++) {
            String text = wanted.get(i).text().strip();
            if (text.isEmpty() || text.length() > ChecklistItem.MAX_TEXT) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "A check needs a text of up to 200 characters");
            }
            if (i < existing.size()) {
                existing.get(i).change(text, wanted.get(i).done());
            } else {
                checklistItemRepository.save(ChecklistItem.add(
                        checklist.getId(), i + 1, text, wanted.get(i).done()));
            }
        }
        for (int i = wanted.size(); i < existing.size(); i++) {
            existing.get(i).remove(clock.instant());
        }
        checklistItemRepository.flush();
    }

    private ChecklistResponse response(ProjectChecklist checklist, CurrentMember member) {
        List<ChecklistItemResponse> items = checklistItemRepository.findByChecklist(checklist.getId()).stream()
                .map(item -> new ChecklistItemResponse(item.getText(), item.isDone()))
                .toList();
        Optional<SignOffResponse> signOff = checklist
                .getSignedAt()
                .map(at -> new SignOffResponse(
                        checklist.getSignerName().orElse(""),
                        at,
                        checklist.getSignatureAttachmentId().orElseThrow()));
        boolean mayReopen = checklist.isSigned()
                && (member.admin() || checklist.getSignedById().equals(Optional.of(member.userId())));
        return new ChecklistResponse(items, signOff, true, mayReopen, checklist.getVersion());
    }

    private ChecklistResponse unsaved() {
        List<ChecklistItemResponse> items = checklistSettingsService.defaultItems().stream()
                .map(text -> new ChecklistItemResponse(text, false))
                .toList();
        return new ChecklistResponse(items, Optional.empty(), false, false, 0);
    }

    private static Subject subject(UUID projectId) {
        return new Subject(Optional.empty(), Optional.empty(), Optional.of(projectId));
    }
}
