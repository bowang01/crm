package nz.co.fernwork.crm.settings.tenantsettings;

import nz.co.fernwork.crm.settings.lifecyclestage.LifecycleStageService;
import nz.co.fernwork.crm.settings.lifecyclestage.StageKind;
import nz.co.fernwork.crm.settings.tenantsettings.dto.CustomerLifecycleSettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveCustomerLifecycleSettingsRequest;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads and changes the settings row of the current tenant. */
@Service
public class TenantSettingsService {

    private final TenantSettingsRepository tenantSettingsRepository;
    private final LifecycleStageService lifecycleStageService;
    private final CurrentUser currentUser;

    TenantSettingsService(
            TenantSettingsRepository tenantSettingsRepository,
            LifecycleStageService lifecycleStageService,
            CurrentUser currentUser) {
        this.tenantSettingsRepository = tenantSettingsRepository;
        this.lifecycleStageService = lifecycleStageService;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public CustomerLifecycleSettingsResponse getCustomerLifecycle() {
        currentUser.requireMember();
        return toResponse(
                tenantSettingsRepository.findCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)));
    }

    /**
     * Locks the chosen stages for share before the settings row, the lock order of docs/architecture.md:
     * a stage save that deletes one of them waits, and then sees it chosen.
     */
    @Transactional
    public CustomerLifecycleSettingsResponse saveCustomerLifecycle(SaveCustomerLifecycleSettingsRequest request) {
        currentUser.requireSettingsManager();
        if (!lifecycleStageService.lockStageOfKind(request.newCustomerStageId(), StageKind.CUSTOMER)
                || !lifecycleStageService.lockStageOfKind(request.wonCustomerStageId(), StageKind.CUSTOMER)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Not a customer status of the tenant");
        }
        TenantSettings settings =
                tenantSettingsRepository.findAndLockCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        settings.checkVersion(request.version());
        settings.changeCustomerLifecycle(
                request.newCustomerStageId(),
                request.wonCustomerStageId(),
                request.showReturnedLabel(),
                request.showResurrectedLabel());
        // Writes the change now, so the response carries the new version
        tenantSettingsRepository.flush();
        return toResponse(settings);
    }

    private static CustomerLifecycleSettingsResponse toResponse(TenantSettings settings) {
        return new CustomerLifecycleSettingsResponse(
                settings.getNewCustomerStageId(),
                settings.getWonCustomerStageId(),
                settings.isShowReturnedLabel(),
                settings.isShowResurrectedLabel(),
                settings.getVersion());
    }
}
