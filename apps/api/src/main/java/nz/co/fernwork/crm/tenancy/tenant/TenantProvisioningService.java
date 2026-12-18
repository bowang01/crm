package nz.co.fernwork.crm.tenancy.tenant;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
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
        UUID tenantId = UuidVersion7Strategy.INSTANCE.generateUuid(null);
        return tenantTransactionRunner.inTenant(tenantId, () -> {
            tenantRepository.save(new Tenant(tenantId, name, clock.instant()));
            roleService.createDefaultRoles();
            tenantCreatedListeners.forEach(listener -> listener.tenantCreated(tenantId));
            return tenantId;
        });
    }
}
