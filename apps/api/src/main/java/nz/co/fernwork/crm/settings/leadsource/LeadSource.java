package nz.co.fernwork.crm.settings.leadsource;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.mail.MailKeys;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * Where customers and leads come from. A third-party source needs a privacy notice (IPP3A). The kind
 * never changes, because records arrived that way; a source in use can be hidden, not deleted.
 */
@Entity
@Table(name = "lead_sources")
public class LeadSource extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 30)
    private LeadSourceKind kind;

    @Column(name = "is_third_party", nullable = false)
    private boolean thirdParty;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** The key in the intake address of the pool (docs/adr/0006-pool-intake.md); null for MANUAL sources. */
    @Column(name = "intake_key", length = 64)
    private String intakeKey;

    /** The mail address of a platform source (docs/adr/0007-email-sms-and-inbox.md); null for other kinds. */
    @Column(name = "intake_mail_key", length = 40)
    private String intakeMailKey;

    /** How its pool enquiries are assigned (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). */
    @Enumerated(EnumType.STRING)
    @Column(name = "assign_mode", nullable = false, length = 30)
    private AssignMode assignMode = AssignMode.MANUAL;

    @Column(name = "assign_to_user_id")
    private UUID assignToUserId;

    @Column(name = "default_enquiry_type_id")
    private UUID defaultEnquiryTypeId;

    protected LeadSource() {}

    LeadSource(String name, LeadSourceKind kind, boolean thirdParty) {
        this.name = name;
        this.kind = kind;
        this.thirdParty = isThirdParty(kind, thirdParty);
        this.active = true;
        this.intakeKey = kind == LeadSourceKind.MANUAL ? null : IntakeKeys.generate();
        this.intakeMailKey = kind == LeadSourceKind.PLATFORM ? MailKeys.generate() : null;
    }

    boolean feedsPool() {
        return kind != LeadSourceKind.MANUAL;
    }

    boolean isPlatform() {
        return kind == LeadSourceKind.PLATFORM;
    }

    Optional<String> getIntakeMailKey() {
        return Optional.ofNullable(intakeMailKey);
    }

    Optional<String> getIntakeKey() {
        return Optional.ofNullable(intakeKey);
    }

    /** The old address stops working at once. Only a source that feeds the pool has a key. */
    void replaceIntakeKey() {
        if (!feedsPool()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Only website and platform sources have an intake key");
        }
        intakeKey = IntakeKeys.generate();
        intakeMailKey = kind == LeadSourceKind.PLATFORM ? MailKeys.generate() : null;
    }

    /**
     * How new pool enquiries are assigned. MANUAL leaves them in the pool (the member is cleared). AUTO needs a
     * source that feeds the pool and the member. The default enquiry type is optional either way: a lead from an
     * enquiry that names no type gets it, or none.
     */
    void assign(AssignMode mode, Optional<UUID> toUserId, Optional<UUID> enquiryTypeId) {
        if (mode == AssignMode.AUTO) {
            if (!feedsPool()) {
                throw new CrmException(
                        ErrorCode.VALIDATION_FAILED, "Only website and platform sources assign enquiries");
            }
            if (toUserId.isEmpty()) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "Automatic assignment needs a member");
            }
        }
        assignMode = mode;
        assignToUserId = mode == AssignMode.AUTO ? toUserId.get() : null;
        defaultEnquiryTypeId = enquiryTypeId.orElse(null);
    }

    AssignMode getAssignMode() {
        return assignMode;
    }

    Optional<UUID> getAssignToUserId() {
        return Optional.ofNullable(assignToUserId);
    }

    Optional<UUID> getDefaultEnquiryTypeId() {
        return Optional.ofNullable(defaultEnquiryTypeId);
    }

    void change(String newName, boolean newThirdParty, boolean newActive) {
        name = newName;
        thirdParty = isThirdParty(kind, newThirdParty);
        active = newActive;
    }

    boolean isThirdParty() {
        return thirdParty;
    }

    boolean isActive() {
        return active;
    }

    LeadSourceKind getKind() {
        return kind;
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    /** A platform collects the person's details, so its enquiries always need the notice. */
    private static boolean isThirdParty(LeadSourceKind kind, boolean thirdParty) {
        return kind == LeadSourceKind.PLATFORM || thirdParty;
    }
}
