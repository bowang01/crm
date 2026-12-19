package nz.co.fernwork.crm.sales.lead;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A stage change as the history query selects it. Missing links are null. */
record LeadHistoryRow(
        UUID id,
        UUID fromStageId,
        String fromStageName,
        UUID toStageId,
        String toStageName,
        BigDecimal amount,
        String reason,
        boolean correction,
        Instant changedAt,
        UUID changedById,
        String changedByName) {}
