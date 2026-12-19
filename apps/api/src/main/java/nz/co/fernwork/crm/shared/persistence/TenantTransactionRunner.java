package nz.co.fernwork.crm.shared.persistence;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs work in a new transaction for a given tenant. Hibernate reads the tenant when the session
 * opens, so the tenant is bound first and the transaction always starts new.
 *
 * <p>Only the tenancy module (sign-in, switching tenant, provisioning) may use this; ArchitectureTests
 * checks it. Background jobs (classes with a JobRunr @Job method) may use it too, and must take the tenant id as an argument (docs/architecture.md, "Background jobs").
 */
@Component
public class TenantTransactionRunner {

    private final TransactionTemplate transactionTemplate;

    TenantTransactionRunner(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public <T> T inTenant(UUID tenantId, Supplier<T> work) {
        Optional<UUID> previous = TenantContext.snapshot();
        TenantContext.bind(tenantId);
        try {
            return transactionTemplate.execute(status -> work.get());
        } finally {
            TenantContext.restore(previous);
        }
    }

    /**
     * Without the tenant condition. Only for the reviewed exception in docs/architecture.md: reading
     * the memberships of the user who signs in, before a tenant is known.
     */
    public <T> T acrossTenants(Supplier<T> work) {
        Optional<UUID> previous = TenantContext.snapshot();
        TenantContext.bindRoot();
        try {
            return transactionTemplate.execute(status -> work.get());
        } finally {
            TenantContext.restore(previous);
        }
    }
}
