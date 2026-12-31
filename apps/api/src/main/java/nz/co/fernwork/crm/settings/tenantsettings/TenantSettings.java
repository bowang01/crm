package nz.co.fernwork.crm.settings.tenantsettings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import nz.co.fernwork.crm.shared.mail.MailKeys;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Company profile, GST, numbering and lifecycle choices of one tenant (one row per tenant). */
@Entity
@Table(name = "tenant_settings")
public class TenantSettings extends BaseEntity {

    @Column(name = "legal_name", length = 200)
    private String legalName;

    @Column(name = "nzbn", length = 13)
    private String nzbn;

    @Column(name = "gst_registered", nullable = false)
    private boolean gstRegistered;

    @Column(name = "gst_number", length = 20)
    private String gstNumber;

    @Column(name = "address", length = 500)
    private String address;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "email", length = 256)
    private String email;

    @Column(name = "website", length = 300)
    private String website;

    @Column(name = "bank_account", length = 30)
    private String bankAccount;

    @Column(name = "quote_prefix", nullable = false, length = 10)
    private String quotePrefix;

    @Column(name = "next_quote_number", nullable = false)
    private int nextQuoteNumber;

    @Column(name = "quote_valid_days", nullable = false)
    private int quoteValidDays;

    @Column(name = "quote_terms")
    private String quoteTerms;

    @Column(name = "invoice_prefix", nullable = false, length = 10)
    private String invoicePrefix;

    @Column(name = "next_invoice_number", nullable = false)
    private int nextInvoiceNumber;

    @Column(name = "payment_days", nullable = false)
    private int paymentDays;

    @Column(name = "invoice_note")
    private String invoiceNote;

    @Column(name = "new_customer_stage_id", nullable = false)
    private UUID newCustomerStageId;

    @Column(name = "won_customer_stage_id", nullable = false)
    private UUID wonCustomerStageId;

    @Column(name = "show_returned_label", nullable = false)
    private boolean showReturnedLabel;

    @Column(name = "show_resurrected_label", nullable = false)
    private boolean showResurrectedLabel;

    /** The texts a project checklist starts from (docs/domain-model.md, "Checklist and sign-off"). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "default_checklist_items", nullable = false)
    private List<String> defaultChecklistItems;

    @Column(name = "review_auto_request", nullable = false)
    private boolean reviewAutoRequest;

    @Column(name = "inbox_key", nullable = false, length = 40)
    private String inboxKey;

    @Column(name = "inbox_lead_source_id")
    private UUID inboxLeadSourceId;

    protected TenantSettings() {}

    static TenantSettings defaults(UUID newCustomerStageId, UUID wonCustomerStageId) {
        TenantSettings settings = new TenantSettings();
        settings.inboxKey = MailKeys.generate();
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
        settings.defaultChecklistItems = List.of(
                "All equipment is on site",
                "Everything is installed as quoted",
                "Tested in front of the customer",
                "Site is left clean",
                "Use and maintenance explained");
        return settings;
    }

    String getInboxKey() {
        return inboxKey;
    }

    Optional<UUID> getInboxLeadSourceId() {
        return Optional.ofNullable(inboxLeadSourceId);
    }

    /** The source a lead made from inbox mail starts with (docs/adr/0018); the caller checked it is MANUAL. */
    void chooseInboxLeadSource(Optional<UUID> sourceId) {
        inboxLeadSourceId = sourceId.orElse(null);
    }

    /** The old inbox address stops working at once. */
    void replaceInboxKey() {
        inboxKey = MailKeys.generate();
    }

    /**
     * The details shown on quotes and invoices. A business registered for GST must give its GST number;
     * one that is not registered has none. Tells whether any column changed.
     */
    boolean changeProfile(CompanyProfile profile) {
        CompanyProfile before = getProfile();
        if (profile.gstRegistered() && profile.gstNumber().isEmpty()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "GST number missing");
        }
        legalName = profile.legalName().orElse(null);
        nzbn = profile.nzbn().orElse(null);
        gstRegistered = profile.gstRegistered();
        gstNumber = profile.gstRegistered() ? profile.gstNumber().orElse(null) : null;
        address = profile.address().orElse(null);
        phone = profile.phone().orElse(null);
        email = profile.email().orElse(null);
        website = profile.website().orElse(null);
        bankAccount = profile.bankAccount().orElse(null);
        return !before.equals(getProfile());
    }

    /**
     * Numbering and terms of quotes and invoices. A next number lower than one already used is allowed:
     * taking a quote number skips the numbers in use (Sprint 5).
     */
    void changeBilling(Billing billing) {
        quotePrefix = billing.quotePrefix();
        nextQuoteNumber = billing.nextQuoteNumber();
        quoteValidDays = billing.quoteValidDays();
        quoteTerms = billing.quoteTerms().orElse(null);
        invoicePrefix = billing.invoicePrefix();
        nextInvoiceNumber = billing.nextInvoiceNumber();
        paymentDays = billing.paymentDays();
        invoiceNote = billing.invoiceNote().orElse(null);
    }

    /**
     * Takes the next free quote number: the counter may have been set lower than a number in use, so
     * numbers in use are skipped, and the counter moves past the one taken. The row must be locked.
     */
    String takeQuoteNumber(Predicate<String> inUse) {
        int number = nextQuoteNumber;
        while (inUse.test(quotePrefix + number)) {
            number = Math.addExact(number, 1);
        }
        nextQuoteNumber = Math.addExact(number, 1);
        return quotePrefix + number;
    }

    /** The same for an invoice made in the CRM. */
    String takeInvoiceNumber(Predicate<String> inUse) {
        int number = nextInvoiceNumber;
        while (inUse.test(invoicePrefix + number)) {
            number = Math.addExact(number, 1);
        }
        nextInvoiceNumber = Math.addExact(number, 1);
        return invoicePrefix + number;
    }

    /** The customer statuses set automatically, and which comeback labels are shown. */
    void changeCustomerLifecycle(
            UUID newCustomerStage, UUID wonCustomerStage, boolean returnedLabel, boolean resurrectedLabel) {
        newCustomerStageId = newCustomerStage;
        wonCustomerStageId = wonCustomerStage;
        showReturnedLabel = returnedLabel;
        showResurrectedLabel = resurrectedLabel;
    }

    /** Whether the customer is asked for a review when a project first becomes Completed, and the checklist start. */
    void changeDelivery(boolean autoRequest, List<String> checklistItems) {
        reviewAutoRequest = autoRequest;
        defaultChecklistItems = List.copyOf(checklistItems);
    }

    public List<String> getDefaultChecklistItems() {
        return List.copyOf(defaultChecklistItems);
    }

    public boolean isReviewAutoRequest() {
        return reviewAutoRequest;
    }

    public UUID getNewCustomerStageId() {
        return newCustomerStageId;
    }

    public UUID getWonCustomerStageId() {
        return wonCustomerStageId;
    }

    public boolean isShowReturnedLabel() {
        return showReturnedLabel;
    }

    public boolean isShowResurrectedLabel() {
        return showResurrectedLabel;
    }

    CompanyProfile getProfile() {
        return new CompanyProfile(
                Optional.ofNullable(legalName),
                Optional.ofNullable(nzbn),
                gstRegistered,
                Optional.ofNullable(gstNumber),
                Optional.ofNullable(address),
                Optional.ofNullable(phone),
                Optional.ofNullable(email),
                Optional.ofNullable(website),
                Optional.ofNullable(bankAccount));
    }

    Billing getBilling() {
        return new Billing(
                quotePrefix,
                nextQuoteNumber,
                quoteValidDays,
                Optional.ofNullable(quoteTerms),
                invoicePrefix,
                nextInvoiceNumber,
                paymentDays,
                Optional.ofNullable(invoiceNote));
    }

    /** Whether quotes add GST (15%). */
    public boolean isGstRegistered() {
        return gstRegistered;
    }

    /** Company profile columns; blank values are empty. */
    record CompanyProfile(
            Optional<String> legalName,
            Optional<String> nzbn,
            boolean gstRegistered,
            Optional<String> gstNumber,
            Optional<String> address,
            Optional<String> phone,
            Optional<String> email,
            Optional<String> website,
            Optional<String> bankAccount) {}

    /** Numbering and terms columns. */
    record Billing(
            String quotePrefix,
            int nextQuoteNumber,
            int quoteValidDays,
            Optional<String> quoteTerms,
            String invoicePrefix,
            int nextInvoiceNumber,
            int paymentDays,
            Optional<String> invoiceNote) {}
}
