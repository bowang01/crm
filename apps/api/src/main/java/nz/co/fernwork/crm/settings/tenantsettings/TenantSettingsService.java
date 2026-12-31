package nz.co.fernwork.crm.settings.tenantsettings;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import nz.co.fernwork.crm.settings.lifecyclestage.LifecycleStageService;
import nz.co.fernwork.crm.settings.lifecyclestage.StageKind;
import nz.co.fernwork.crm.settings.tenantsettings.TenantSettings.Billing;
import nz.co.fernwork.crm.settings.tenantsettings.TenantSettings.CompanyProfile;
import nz.co.fernwork.crm.settings.tenantsettings.dto.BillingSettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.CompanyProfileResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.CustomerLifecycleSettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.DeliverySettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveBillingSettingsRequest;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveCompanyProfileRequest;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveCustomerLifecycleSettingsRequest;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveDeliverySettingsRequest;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService.TenantProfile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reads and changes the settings row of the current tenant. */
@Service
public class TenantSettingsService {

    private final TenantSettingsRepository tenantSettingsRepository;
    private final LifecycleStageService lifecycleStageService;
    private final TenantProfileService tenantProfileService;
    private final EntityManager entityManager;
    private final CurrentUser currentUser;

    TenantSettingsService(
            TenantSettingsRepository tenantSettingsRepository,
            LifecycleStageService lifecycleStageService,
            TenantProfileService tenantProfileService,
            EntityManager entityManager,
            CurrentUser currentUser) {
        this.tenantSettingsRepository = tenantSettingsRepository;
        this.lifecycleStageService = lifecycleStageService;
        this.tenantProfileService = tenantProfileService;
        this.entityManager = entityManager;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public CompanyProfileResponse getProfile() {
        currentUser.requireMember();
        return toProfileResponse(tenantProfileService.current(), findCurrent());
    }

    /**
     * Renames the tenant, then changes the settings row. The tenant row is locked before the settings
     * row, the lock order of docs/architecture.md; a stale version rolls the rename back. The version of
     * the settings row goes up on every save, also when only the name changed, so a save based on the old
     * version cannot put the old name back.
     */
    @Transactional
    public CompanyProfileResponse saveProfile(SaveCompanyProfileRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        tenantProfileService.renameCurrent(request.name().strip());
        TenantSettings settings = findAndLockCurrent();
        settings.checkVersion(request.version());
        boolean changed = settings.changeProfile(new CompanyProfile(
                clean(request.legalName()),
                clean(request.nzbn()),
                request.gstRegistered(),
                clean(request.gstNumber()),
                clean(request.address()),
                clean(request.phone()),
                clean(request.email()),
                clean(request.website()),
                clean(request.bankAccount())));
        if (!changed) {
            // Only the name, or nothing, changed: the row is not written by itself
            entityManager.lock(settings, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }
        tenantSettingsRepository.flush();
        return toProfileResponse(tenantProfileService.current(), settings);
    }

    /**
     * The company profile without a signed-in member, for the quote document that a background job attaches to
     * an email (settings.spi.QuoteLetterheadService). The tenant condition still applies.
     */
    @Transactional(readOnly = true)
    public CompanyProfileResponse getProfileForDocument() {
        return toProfileResponse(tenantProfileService.current(), findCurrent());
    }

    /** The quote terms without a signed-in member; see {@link #getProfileForDocument()}. */
    @Transactional(readOnly = true)
    public BillingSettingsResponse getBillingForDocument() {
        return toBillingResponse(findCurrent());
    }

    @Transactional(readOnly = true)
    public BillingSettingsResponse getBilling() {
        currentUser.requireMember();
        return toBillingResponse(findCurrent());
    }

    @Transactional
    public BillingSettingsResponse saveBilling(SaveBillingSettingsRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        TenantSettings settings = findAndLockCurrent();
        settings.checkVersion(request.version());
        settings.changeBilling(new Billing(
                request.quotePrefix(),
                request.nextQuoteNumber(),
                request.quoteValidDays(),
                clean(request.quoteTerms()),
                request.invoicePrefix(),
                request.nextInvoiceNumber(),
                request.paymentDays(),
                clean(request.invoiceNote())));
        tenantSettingsRepository.flush();
        return toBillingResponse(settings);
    }

    @Transactional(readOnly = true)
    public CustomerLifecycleSettingsResponse getCustomerLifecycle() {
        currentUser.requireMember();
        return toLifecycleResponse(findCurrent());
    }

    /**
     * Locks the chosen stages for share before the settings row, the lock order of docs/architecture.md:
     * a stage save that deletes one of them waits, and then sees it chosen.
     */
    @Transactional
    public CustomerLifecycleSettingsResponse saveCustomerLifecycle(SaveCustomerLifecycleSettingsRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        if (!lifecycleStageService.lockStageOfKind(request.newCustomerStageId(), StageKind.CUSTOMER)
                || !lifecycleStageService.lockStageOfKind(request.wonCustomerStageId(), StageKind.CUSTOMER)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Not a customer status of the tenant");
        }
        TenantSettings settings = findAndLockCurrent();
        settings.checkVersion(request.version());
        settings.changeCustomerLifecycle(
                request.newCustomerStageId(),
                request.wonCustomerStageId(),
                request.showReturnedLabel(),
                request.showResurrectedLabel());
        // Writes the change now, so the response carries the new version
        tenantSettingsRepository.flush();
        return toLifecycleResponse(settings);
    }

    @Transactional(readOnly = true)
    public DeliverySettingsResponse getDelivery() {
        currentUser.requireMember();
        return toDeliveryResponse(findCurrent());
    }

    @Transactional
    public DeliverySettingsResponse saveDelivery(SaveDeliverySettingsRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        TenantSettings settings = findAndLockCurrent();
        settings.checkVersion(request.version());
        settings.changeDelivery(
                request.reviewAutoRequest(),
                request.defaultChecklistItems().stream().map(String::strip).toList());
        tenantSettingsRepository.flush();
        return toDeliveryResponse(settings);
    }

    /** Whether a finished project asks its customer for a review; for work that has no member, read every time. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public boolean reviewAutoRequest() {
        return tenantSettingsRepository.findReviewAutoRequest().orElse(false);
    }

    /** The checks a new project checklist starts from; for work that has no member. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<String> defaultChecklistItems() {
        return findCurrent().getDefaultChecklistItems();
    }

    private static DeliverySettingsResponse toDeliveryResponse(TenantSettings settings) {
        return new DeliverySettingsResponse(
                settings.isReviewAutoRequest(), settings.getDefaultChecklistItems(), settings.getVersion());
    }

    /** The status a customer gets with its first owner, read without locking the settings row. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID newCustomerStageId() {
        return tenantSettingsRepository
                .findNewCustomerStageId()
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /**
     * Locks the settings row, always the last lock of the transaction, takes the next free quote number and
     * reads the GST registration with the same lock, so the quote gets the rate in force with its number.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public QuoteIssue takeQuoteNumber(Predicate<String> inUse) {
        TenantSettings settings = findAndLockCurrent();
        String number = settings.takeQuoteNumber(inUse);
        tenantSettingsRepository.flush();
        return new QuoteIssue(number, settings.isGstRegistered());
    }

    /** Whether the business adds GST, read without loading the settings row, so it can still be locked later. */
    @Transactional(readOnly = true)
    public boolean gstRegistered() {
        return tenantSettingsRepository.findGstRegistered().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /** Locks the settings row, always the last lock of the transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForInvoice() {
        findAndLockCurrent();
    }

    /** Takes the next free invoice number with the settings row locked, always the last lock of the transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String takeInvoiceNumber(Predicate<String> inUse) {
        String number = findAndLockCurrent().takeInvoiceNumber(inUse);
        tenantSettingsRepository.flush();
        return number;
    }

    /** A quote number just taken, and whether the business adds GST. */
    public record QuoteIssue(String number, boolean gstRegistered) {}

    /** The status a customer gets when one of its leads is won, read without locking the settings row. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID wonCustomerStageId() {
        return tenantSettingsRepository
                .findWonCustomerStageId()
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private TenantSettings findCurrent() {
        return tenantSettingsRepository.findCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /** Always the last lock of a transaction. */
    private TenantSettings findAndLockCurrent() {
        return tenantSettingsRepository.findAndLockCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /** Stripped; blank or left out is empty. */
    private static Optional<String> clean(Optional<String> value) {
        return Objects.requireNonNullElse(value, Optional.<String>empty())
                .map(String::strip)
                .filter(text -> !text.isEmpty());
    }

    private static CompanyProfileResponse toProfileResponse(TenantProfile tenant, TenantSettings settings) {
        CompanyProfile profile = settings.getProfile();
        return new CompanyProfileResponse(
                tenant.name(),
                profile.legalName(),
                profile.nzbn(),
                profile.gstRegistered(),
                profile.gstNumber(),
                profile.address(),
                profile.phone(),
                profile.email(),
                profile.website(),
                profile.bankAccount(),
                tenant.timeZone(),
                tenant.currency(),
                settings.getVersion());
    }

    private static BillingSettingsResponse toBillingResponse(TenantSettings settings) {
        Billing billing = settings.getBilling();
        return new BillingSettingsResponse(
                billing.quotePrefix(),
                billing.nextQuoteNumber(),
                billing.quoteValidDays(),
                billing.quoteTerms(),
                billing.invoicePrefix(),
                billing.nextInvoiceNumber(),
                billing.paymentDays(),
                billing.invoiceNote(),
                settings.getVersion());
    }

    private static CustomerLifecycleSettingsResponse toLifecycleResponse(TenantSettings settings) {
        return new CustomerLifecycleSettingsResponse(
                settings.getNewCustomerStageId(),
                settings.getWonCustomerStageId(),
                settings.isShowReturnedLabel(),
                settings.isShowResurrectedLabel(),
                settings.getVersion());
    }
}
