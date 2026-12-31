package nz.co.fernwork.crm.sales.lead;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Filters of the lead list and board; all are combined. */
record LeadListFilter(
        Optional<String> q,
        Optional<UUID> stageId,
        Optional<LeadState> state,
        Optional<Boolean> hasQuote,
        Optional<UUID> sourceId,
        Optional<UUID> ownerId,
        Optional<UUID> customerId,
        Optional<Instant> closedFrom) {

    static LeadListFilter board(Optional<String> q, Optional<UUID> sourceId, Optional<UUID> ownerId) {
        return new LeadListFilter(
                q,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                sourceId,
                ownerId,
                Optional.empty(),
                Optional.empty());
    }
}
