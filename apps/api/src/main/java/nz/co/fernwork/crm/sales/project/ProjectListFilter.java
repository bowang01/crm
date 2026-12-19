package nz.co.fernwork.crm.sales.project;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Filters of the project list and board; all are combined. nameCustomerIds are the customers whose name
 * matches the search text, which the service looks up, so a project of a colleague's customer is found too.
 */
record ProjectListFilter(
        Optional<String> q,
        Optional<UUID> stageId,
        Optional<ProjectState> state,
        Optional<UUID> ownerId,
        Optional<UUID> customerId,
        Optional<Instant> completedFrom,
        List<UUID> nameCustomerIds) {

    static ProjectListFilter board(Optional<String> q, Optional<UUID> ownerId) {
        return new ProjectListFilter(
                q, Optional.empty(), Optional.empty(), ownerId, Optional.empty(), Optional.empty(), List.of());
    }
}
