package nz.co.fernwork.crm.sales.spi;

import java.util.UUID;

/**
 * Called in the transaction in which a customer answered a quote on its public page (docs/adr/0010-delivery-wrap-up.md).
 * The activities module tells the member in charge. The record is the lead of the quote, or its project when the
 * quote is on a project.
 */
public interface QuoteAnsweredListener {

    void quoteAnswered(UUID recipientUserId, boolean accepted, boolean recordIsLead, UUID recordId);
}
