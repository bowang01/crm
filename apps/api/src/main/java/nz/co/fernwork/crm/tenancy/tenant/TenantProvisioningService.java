package nz.co.fernwork.crm.tenancy.tenant;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.role.RoleService;
import nz.co.fernwork.crm.tenancy.spi.TenantCreatedListener;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.stereotype.Service;

/**
 * Creates a tenant with everything it starts with: the roles Sales rep, Manager and Admin, and
 * through {@link TenantCreatedListener} the tenant settings and lifecycle stages. One transaction.
 */
@Service
public class TenantProvisioningService {

    private final TenantRepository tenantRepository;
    private final RoleService roleService;
    private final List<TenantCreatedListener> tenantCreatedListeners;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final Clock clock;

    TenantProvisioningService(
            TenantRepository tenantRepository,
            RoleService roleService,
            List<TenantCreatedListener> tenantCreatedListeners,
            TenantTransactionRunner tenantTransactionRunner,
            Clock clock) {
        this.tenantRepository = tenantRepository;
        this.roleService = roleService;
        this.tenantCreatedListeners = tenantCreatedListeners;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.clock = clock;
    }

    public UUID createTenant(String name) {
        return openTenant(name, "Pacific/Auckland", TenantStatus.TRIAL, tenantId -> tenantId);
    }

    /**
     * Opens a business (docs/adr/0017) with its roles, settings and stages, then runs thenInTenant with its id
     * inside the new tenant in the same transaction, so the business never exists without what the caller adds
     * (its first admin and the audit entry). Returns what thenInTenant returned.
     */
    public <T> T openTenant(String name, String timeZone, TenantStatus status, Function<UUID, T> thenInTenant) {
        UUID tenantId = UuidVersion7Strategy.INSTANCE.generateUuid(null);
        return tenantTransactionRunner.inTenant(tenantId, () -> {
            tenantRepository.save(Tenant.open(tenantId, name, timeZone, status, clock.instant()));
            roleService.createDefaultRoles();
            tenantCreatedListeners.forEach(listener -> listener.tenantCreated(tenantId));
            return thenInTenant.apply(tenantId);
        });
    }

    /**
     * A platform admin changes the status of a business; onChanged runs in the same transaction when the status
     * did change. NOT_FOUND when the business is gone, CONFLICT for a move that is not allowed.
     */
    public void changeStatus(UUID tenantId, TenantStatus status, Runnable onChanged) {
        tenantTransactionRunner.inTenant(tenantId, () -> {
            boolean changed = tenantRepository
                    .findAndLockById(tenantId)
                    .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND))
                    .changeStatus(status, clock.instant());
            if (changed) {
                onChanged.run();
            }
            return changed;
        });
    }
}
