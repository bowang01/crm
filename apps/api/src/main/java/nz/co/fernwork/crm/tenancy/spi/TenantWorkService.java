package nz.co.fernwork.crm.tenancy.spi;

import java.util.UUID;
import java.util.function.Supplier;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import org.springframework.stereotype.Service;

/**
 * Runs work for a tenant in a request that has no session, because the tenant is decided by something
 * else than the session. Only the public pool intake uses it: the tenant comes from the key of the intake
 * address, which settings.spi.LeadSourceIntakeService looked up (docs/adr/0006-pool-intake.md). The work
 * runs in its own new transaction, with the tenant condition and the soft-delete filter on.
 */
@Service
public class TenantWorkService {

    private final TenantTransactionRunner tenantTransactionRunner;

    TenantWorkService(TenantTransactionRunner tenantTransactionRunner) {
        this.tenantTransactionRunner = tenantTransactionRunner;
    }

    public <T> T inTenant(UUID tenantId, Supplier<T> work) {
        return tenantTransactionRunner.inTenant(tenantId, work);
    }
}
