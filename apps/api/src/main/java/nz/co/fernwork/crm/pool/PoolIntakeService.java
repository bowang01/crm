package nz.co.fernwork.crm.pool;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.pool.dto.PublicEnquiryRequest;
import nz.co.fernwork.crm.pool.spi.PoolEnquiryArrivedListener;
import nz.co.fernwork.crm.settings.spi.LeadSourceIntakeService;
import nz.co.fernwork.crm.settings.spi.LeadSourceIntakeService.IntakeSource;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedSource;
import nz.co.fernwork.crm.shared.persistence.TenantContext;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.TenantWorkService;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Puts an enquiry sent to a public intake address into the pool of the tenant the key belongs to
 * (docs/adr/0006-pool-intake.md). There is no session: the tenant comes from the key only. Nothing sent is
 * ever logged.
 */
@Service
public class PoolIntakeService {

    /** The unique index that stores a platform's lead once per source (V18). */
    private static final String EXTERNAL_ID_INDEX = "ux_pool_enquiries_external_id";

    private final LeadSourceIntakeService leadSourceIntakeService;
    private final TenantWorkService tenantWorkService;
    private final SettingsLinkService settingsLinkService;
    private final PoolEnquiryRepository poolEnquiryRepository;
    private final IntakeRateLimiter intakeRateLimiter;
    private final List<PoolEnquiryArrivedListener> poolEnquiryArrivedListeners;

    PoolIntakeService(
            LeadSourceIntakeService leadSourceIntakeService,
            TenantWorkService tenantWorkService,
            SettingsLinkService settingsLinkService,
            PoolEnquiryRepository poolEnquiryRepository,
            IntakeRateLimiter intakeRateLimiter,
            List<PoolEnquiryArrivedListener> poolEnquiryArrivedListeners) {
        this.leadSourceIntakeService = leadSourceIntakeService;
        this.tenantWorkService = tenantWorkService;
        this.settingsLinkService = settingsLinkService;
        this.poolEnquiryRepository = poolEnquiryRepository;
        this.intakeRateLimiter = intakeRateLimiter;
        this.poolEnquiryArrivedListeners = poolEnquiryArrivedListeners;
    }

    /**
     * In this order: the key (NOT_FOUND for a wrong key or a hidden source; those count against the address),
     * the limits of the address and of the source, the honeypot (accepted and thrown away), the checks of the
     * fields, then the enquiry is stored.
     */
    public void accept(String key, PublicEnquiryRequest request, String clientAddress) {
        IntakeSource source = leadSourceIntakeService.findByKey(key).orElseThrow(() -> {
            intakeRateLimiter.hitUnknownKey(clientAddress);
            return new CrmException(ErrorCode.NOT_FOUND);
        });
        // A request over the limit of its address does not count against the source
        intakeRateLimiter.hitSourceAndAddress(source.sourceId(), clientAddress);
        intakeRateLimiter.hitSource(source.sourceId());
        if (clean(request.website()).isPresent()) {
            return;
        }
        checkLengths(request);
        String name = clean(request.name())
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "A name is needed"));
        Optional<String> email = clean(request.email());
        Optional<String> phone = clean(request.phone());
        if (email.isEmpty() && phone.isEmpty()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "An email or a phone is needed");
        }
        if (email.isPresent() && !looksLikeEmail(email.get())) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The email is not valid");
        }
        tenantWorkService.inTenant(source.tenantId(), () -> {
            store(source.sourceId(), name, email, phone, request, Optional.empty(), Optional.empty());
            return null;
        });
    }

    /** What became of a lead an ad platform delivered. */
    public enum PlatformLeadResult {
        STORED,
        /** The source already had it: platforms may deliver a lead more than once. */
        DUPLICATE,
        /** The source was hidden or deleted meanwhile. */
        SOURCE_GONE
    }

    /**
     * A lead an ad platform delivered with the intake key of a source (Google Ads lead forms,
     * docs/adr/0013-lead-ad-intake.md). The key and the limits are checked as for a website form.
     */
    public PlatformLeadResult acceptPlatformLead(String key, PlatformLead lead, String clientAddress) {
        IntakeSource source = leadSourceIntakeService.findByKey(key).orElseThrow(() -> {
            intakeRateLimiter.hitUnknownKey(clientAddress);
            return new CrmException(ErrorCode.NOT_FOUND);
        });
        intakeRateLimiter.hitSourceAndAddress(source.sourceId(), clientAddress);
        intakeRateLimiter.hitSource(source.sourceId());
        return storePlatformLeadInTenant(source.tenantId(), source.sourceId(), lead);
    }

    /**
     * A platform lead written in its own transaction in the tenant (the Google webhook and the Meta lead job). Two
     * deliveries of the same lead at the same moment both find it new; the unique index lets one in and the other is
     * answered as a duplicate.
     */
    public PlatformLeadResult storePlatformLeadInTenant(UUID tenantId, UUID sourceId, PlatformLead lead) {
        try {
            return tenantWorkService.inTenant(tenantId, () -> storePlatformLead(sourceId, lead));
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && EXTERNAL_ID_INDEX.equals(violation.getConstraintName())) {
                return PlatformLeadResult.DUPLICATE;
            }
            throw e;
        }
    }

    /**
     * A lead an ad platform delivered for a source, written in the tenant's transaction that the caller runs. A lead
     * the source already has, deleted or not, is not stored again.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public PlatformLeadResult storePlatformLead(UUID sourceId, PlatformLead lead) {
        // No exception for a source that is gone: it would mark the caller's transaction rollback-only. Only a shown
        // platform source takes lead ads: it always needs the privacy notice, a website source does not (IPP3A)
        if (settingsLinkService
                .lockSource(sourceId)
                .filter(PoolIntakeService::takesLeadAds)
                .isEmpty()) {
            return PlatformLeadResult.SOURCE_GONE;
        }
        UUID tenantId = TenantContext.currentTenant().orElseThrow();
        if (poolEnquiryRepository.existsExternal(tenantId, sourceId, lead.externalId())) {
            return PlatformLeadResult.DUPLICATE;
        }
        PublicEnquiryRequest request = new PublicEnquiryRequest(
                lead.name(),
                lead.email().orElse(null),
                lead.phone().orElse(null),
                lead.company().orElse(null),
                lead.message().orElse(null),
                null,
                lead.detail(),
                null,
                null,
                null);
        store(
                sourceId,
                lead.name(),
                lead.email(),
                lead.phone(),
                request,
                Optional.empty(),
                Optional.of(lead.externalId()));
        return PlatformLeadResult.STORED;
    }

    /**
     * An enquiry that arrived as an email to the mail address of a platform source (docs/adr/0007-email-sms-and-inbox.md),
     * written in the tenant's transaction that the caller runs. False, and nothing stored, when the source is hidden or gone.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean storeFromMail(
            UUID sourceId, String name, String email, String detail, String message, UUID conversationId) {
        // No exception for a source that is gone: it would mark the caller's transaction rollback-only
        if (settingsLinkService
                .lockSource(sourceId)
                .filter(LinkedSource::active)
                .isEmpty()) {
            return false;
        }
        PublicEnquiryRequest request = new PublicEnquiryRequest(
                name, email, null, null, trimTo(message, 5000), null, trimTo(detail, 300), null, null, null);
        store(
                sourceId,
                name,
                Optional.of(email),
                Optional.empty(),
                request,
                Optional.of(conversationId),
                Optional.empty());
        return true;
    }

    private static String trimTo(String text, int max) {
        return text == null ? null : text.length() <= max ? text : text.substring(0, max);
    }

    /** The lengths of the fields, checked after the honeypot so a robot with long fields is still accepted. */
    private static void checkLengths(PublicEnquiryRequest request) {
        boolean tooLong = tooLong(request.name(), 200)
                || tooLong(request.email(), 256)
                || tooLong(request.phone(), 30)
                || tooLong(request.company(), 200)
                || tooLong(request.message(), 5000)
                || tooLong(request.type(), 100)
                || tooLong(request.detail(), 300);
        if (tooLong) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A field is too long");
        }
    }

    private static boolean tooLong(String value, int max) {
        return value != null && value.length() > max;
    }

    /** An invented website enquiry of the demo business (docs/adr/0024), in the caller's transaction of it. */
    @Transactional(propagation = Propagation.MANDATORY)
    void storeDemoEnquiry(UUID sourceId, PublicEnquiryRequest request) {
        store(
                sourceId,
                request.name(),
                clean(request.email()),
                clean(request.phone()),
                request,
                Optional.empty(),
                Optional.empty());
    }

    /**
     * In the tenant's transaction: the source is locked for share, so it is not deleted meanwhile. When the source
     * assigns automatically, the listeners are told after the commit, so the enquiry is stored whatever happens then.
     */
    private void store(
            UUID sourceId,
            String name,
            Optional<String> email,
            Optional<String> phone,
            PublicEnquiryRequest request,
            Optional<UUID> conversationId,
            Optional<String> externalId) {
        LinkedSource source = settingsLinkService
                .lockSource(sourceId)
                .filter(LinkedSource::active)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        Optional<UUID> enquiryTypeId = clean(request.type()).flatMap(settingsLinkService::lockShownEnquiryTypeByName);
        PoolEnquiry enquiry = poolEnquiryRepository.save(new PoolEnquiry(new PoolEnquiry.Received(
                sourceId,
                clean(request.detail()).orElse(null),
                enquiryTypeId.orElse(null),
                name,
                clean(request.company()).orElse(null),
                phone.orElse(null),
                email.orElse(null),
                clean(request.message()).orElse(null),
                source.thirdParty() ? PoolPrivacyNotice.PENDING : PoolPrivacyNotice.NOT_REQUIRED,
                Boolean.TRUE.equals(request.consentEmail()),
                Boolean.TRUE.equals(request.consentSms()),
                conversationId.orElse(null),
                externalId.orElse(null))));
        poolEnquiryRepository.flush();
        source.autoAssignTo().ifPresent(assignTo -> afterCommit(enquiry.getId(), assignTo));
    }

    private void afterCommit(UUID enquiryId, UUID assignTo) {
        UUID tenantId = TenantContext.currentTenant().orElseThrow();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                poolEnquiryArrivedListeners.forEach(listener -> listener.enquiryArrived(tenantId, enquiryId, assignTo));
            }
        });
    }

    /** Whether a source may take leads from ad platforms: shown and of kind PLATFORM (docs/adr/0013). */
    public static boolean takesLeadAds(LinkedSource source) {
        return source.active() && source.platform();
    }

    /** Trimmed, empty becomes absent. */
    private static Optional<String> clean(String value) {
        return Optional.ofNullable(value).map(String::strip).filter(text -> !text.isEmpty());
    }

    /** Something@something.something without spaces: the form is not a place to check addresses harder. */
    private static boolean looksLikeEmail(String value) {
        int at = value.indexOf('@');
        return at > 0
                && at == value.lastIndexOf('@')
                && value.indexOf('.', at) > at + 1
                && !value.endsWith(".")
                && value.chars().noneMatch(Character::isWhitespace);
    }
}
