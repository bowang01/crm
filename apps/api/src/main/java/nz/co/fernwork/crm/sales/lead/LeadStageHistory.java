package nz.co.fernwork.crm.sales.lead;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * One stage change of a lead, with the amount at that moment, the reason and whether it was a correction.
 * The user who made it is created_by_id. Never changed after it is written; access follows the lead.
 */
@Entity
@Table(name = "lead_stage_history")
public class LeadStageHistory extends BaseEntity {

    @Column(name = "lead_id", nullable = false, updatable = false)
    private UUID leadId;

    @Column(name = "from_stage_id", updatable = false)
    private UUID fromStageId;

    @Column(name = "to_stage_id", nullable = false, updatable = false)
    private UUID toStageId;

    @Column(name = "amount", precision = 18, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(name = "reason", length = 500, updatable = false)
    private String reason;

    @Column(name = "is_correction", nullable = false, updatable = false)
    private boolean correction;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    protected LeadStageHistory() {}

    LeadStageHistory(
            UUID leadId,
            Optional<UUID> fromStageId,
            UUID toStageId,
            Optional<BigDecimal> amount,
            Optional<String> reason,
            boolean correction,
            Instant changedAt) {
        this.leadId = leadId;
        this.fromStageId = fromStageId.orElse(null);
        this.toStageId = toStageId;
        this.amount = amount.orElse(null);
        this.reason = reason.orElse(null);
        this.correction = correction;
        this.changedAt = changedAt;
    }

    Optional<UUID> getFromStageId() {
        return Optional.ofNullable(fromStageId);
    }

    UUID getToStageId() {
        return toStageId;
    }

    Optional<String> getReason() {
        return Optional.ofNullable(reason);
    }

    boolean isCorrection() {
        return correction;
    }
}
