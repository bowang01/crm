package nz.co.fernwork.crm.compliance.privacyrequest;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A person's request to see, correct or delete the data held about them (Privacy Act 2020). It is kept as
 * the record that the business answered in time; it holds no personal information, only the customer id,
 * which is cleared when the customer is purged.
 */
@Entity
@Table(name = "privacy_requests")
public class PrivacyRequestRecord extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 30)
    private PrivacyRequestType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private PrivacyRequestStatus status;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "due_at", nullable = false, updatable = false)
    private Instant dueAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "handled_by_id")
    private UUID handledById;

    @Column(name = "outcome_note")
    private String outcomeNote;

    protected PrivacyRequestRecord() {}

    static PrivacyRequestRecord open(PrivacyRequestType type, UUID customerId, Instant receivedAt, Instant dueAt) {
        PrivacyRequestRecord request = new PrivacyRequestRecord();
        request.type = type;
        request.status = PrivacyRequestStatus.OPEN;
        request.customerId = customerId;
        request.receivedAt = receivedAt;
        request.dueAt = dueAt;
        return request;
    }

    PrivacyRequestType getType() {
        return type;
    }

    PrivacyRequestStatus getStatus() {
        return status;
    }

    Optional<UUID> getCustomerId() {
        return Optional.ofNullable(customerId);
    }

    /** The request was answered by the member. A purge also forgets the customer id. */
    void complete(UUID memberId, Instant now, String note) {
        requireOpen();
        status = PrivacyRequestStatus.COMPLETED;
        completedAt = now;
        handledById = memberId;
        outcomeNote = note;
        if (type == PrivacyRequestType.PURGE) {
            customerId = null;
        }
    }

    /** An export is allowed again after the request is completed; the first one completes it. */
    void completeOnFirstExport(UUID memberId, Instant now) {
        if (status == PrivacyRequestStatus.OPEN) {
            complete(memberId, now, "Data exported");
        }
    }

    void decline(UUID memberId, Instant now, String note) {
        requireOpen();
        status = PrivacyRequestStatus.DECLINED;
        completedAt = now;
        handledById = memberId;
        outcomeNote = note;
    }

    private void requireOpen() {
        if (status != PrivacyRequestStatus.OPEN) {
            throw new CrmException(ErrorCode.CONFLICT, "The request is already answered");
        }
    }
}
