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
            store(source.sourceId(), name, email, phone, request, Optional.empty());
            return null;
        });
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
        store(sourceId, name, Optional.of(email), Optional.empty(), request, Optional.of(conversationId));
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
            Optional<UUID> conversationId) {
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
                conversationId.orElse(null))));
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
