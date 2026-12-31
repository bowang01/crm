package nz.co.fernwork.crm.shared.persistence;

import jakarta.persistence.PrePersist;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;

/** Fills the timestamps and the creator, and refuses hard deletes (business rows are soft-deleted). */
class BaseEntityListener {

    @PrePersist
    void prePersist(BaseEntity entity) {
        // created_by_id must be a member of the tenant the row belongs to (foreign key)
        UUID createdBy = CurrentUser.boundMember()
                .filter(member -> TenantContext.currentTenant().equals(Optional.of(member.tenantId())))
                .map(CurrentMember::userId)
                .orElse(null);
        entity.onCreate(Instant.now(), createdBy);
    }

    @PreUpdate
    void preUpdate(BaseEntity entity) {
        entity.onUpdate(Instant.now());
    }

    @PreRemove
    void preRemove(BaseEntity entity) {
        throw new UnsupportedOperationException("Business rows are soft-deleted; only the privacy purge removes them");
    }
}
