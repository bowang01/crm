package nz.co.fernwork.crm.sales.spi;

import java.util.UUID;

/**
 * Called in the transaction that wins a lead, after its project is written. The lead's quotes, activities,
 * tasks, meetings and files are linked to the project as well, also those of colleagues
 * (docs/domain-model.md, "Winning"). Quotes from Sprint 5; the others when their modules exist.
 */
public interface LeadWonListener {

    void leadWon(UUID leadId, UUID projectId);
}
