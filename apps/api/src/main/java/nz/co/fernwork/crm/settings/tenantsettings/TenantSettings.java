package nz.co.fernwork.crm.settings.tenantsettings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * Company profile, GST, numbering and lifecycle choices of one tenant (one row per tenant). Sprint 2
 * maps the profile columns and adds editing; here only the columns a new tenant needs.
 */
@Entity
@Table(name = "tenant_settings")
public class TenantSettings extends BaseEntity {

    @Column(name = "gst_registered", nullable = false)
    private boolean gstRegistered;

    @Column(name = "quote_prefix", nullable = false, length = 10)
    private String quotePrefix;

    @Column(name = "next_quote_number", nullable = false)
    private int nextQuoteNumber;

    @Column(name = "quote_valid_days", nullable = false)
    private int quoteValidDays;

    @Column(name = "invoice_prefix", nullable = false, length = 10)
    private String invoicePrefix;

    @Column(name = "next_invoice_number", nullable = false)
    private int nextInvoiceNumber;

    @Column(name = "payment_days", nullable = false)
    private int paymentDays;

    @Column(name = "new_customer_stage_id", nullable = false)
    private UUID newCustomerStageId;

    @Column(name = "won_customer_stage_id", nullable = false)
    private UUID wonCustomerStageId;

    @Column(name = "show_returned_label", nullable = false)
    private boolean showReturnedLabel;

    @Column(name = "show_resurrected_label", nullable = false)
    private boolean showResurrectedLabel;

    protected TenantSettings() {}

    static TenantSettings defaults(UUID newCustomerStageId, UUID wonCustomerStageId) {
        TenantSettings settings = new TenantSettings();
        settings.gstRegistered = true;
        settings.quotePrefix = "Q-";
        settings.nextQuoteNumber = 1;
        settings.quoteValidDays = 30;
        settings.invoicePrefix = "INV-";
        settings.nextInvoiceNumber = 1;
        settings.paymentDays = 20;
        settings.newCustomerStageId = newCustomerStageId;
        settings.wonCustomerStageId = wonCustomerStageId;
        settings.showReturnedLabel = true;
        settings.showResurrectedLabel = true;
        return settings;
    }
}
