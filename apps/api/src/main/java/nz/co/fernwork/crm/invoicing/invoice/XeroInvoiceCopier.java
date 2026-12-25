package nz.co.fernwork.crm.invoicing.invoice;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import nz.co.fernwork.crm.activities.spi.InvoiceNotificationService;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Copies what Xero answered onto one invoice, for the sync job and for a member's refresh (docs/adr/0009, 0015).
 * The owner is told once when it is now paid and once when it is overdue.
 */
@Component
class XeroInvoiceCopier {

    private final InvoiceNotificationService invoiceNotificationService;
    private final Clock clock;

    XeroInvoiceCopier(InvoiceNotificationService invoiceNotificationService, Clock clock) {
        this.invoiceNotificationService = invoiceNotificationService;
        this.clock = clock;
    }

    /**
     * Applies Xero's answer, asked at askedAt. Empty: Xero did not know the invoice, so it is asked about later than
     * the others. An answer older than a member's change saved after askedAt is ignored. Runs inside the tenant.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void copy(Invoice invoice, Optional<XeroInvoice> fromXero, Instant askedAt, LocalDate today) {
        if (fromXero.isEmpty()) {
            invoice.markSyncAsked(askedAt);
            return;
        }
        if (invoice.syncedAfter(askedAt)) {
            return;
        }
        if (invoice.applyFromXero(fromXero.get(), askedAt, today)) {
            invoice.getProjectId()
                    .ifPresent(projectId -> invoiceNotificationService.invoicePaid(invoice.getOwnerId(), projectId));
        }
        tellIfOverdue(invoice, today);
    }

    /** Tells the owner once that the invoice is overdue. Runs inside the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    void tellIfOverdue(Invoice invoice, LocalDate today) {
        if (!invoice.overdueNoticeDue(today)) {
            return;
        }
        invoice.getProjectId()
                .ifPresent(projectId -> invoiceNotificationService.invoiceOverdue(invoice.getOwnerId(), projectId));
        invoice.markOverdueNotified(clock.instant());
    }
}
