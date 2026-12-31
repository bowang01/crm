package nz.co.fernwork.crm.tenancy.spi;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.TenantContext;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.tenant.Tenant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tenant row of the current business, for the company profile in settings. tenants is a platform
 * table without the tenant condition, so the id always comes from the session here, never from a caller.
 */
@Service
public class TenantProfileService {

    private static final String SELECT_CURRENT =
            "select tenant from Tenant tenant where tenant.id = :id and tenant.deletedAt is null";

    private final EntityManager entityManager;
    private final CurrentUser currentUser;
    private final Clock clock;

    TenantProfileService(EntityManager entityManager, CurrentUser currentUser, Clock clock) {
        this.entityManager = entityManager;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TenantProfile current() {
        Tenant tenant = find(LockModeType.NONE);
        return new TenantProfile(tenant.getName(), tenant.getTimeZone(), tenant.getCurrency());
    }

    /**
     * Renames the current business in the caller's transaction. Only a new name locks and changes the
     * tenant row, before any tenant_settings lock (docs/architecture.md, "Settings rows in use").
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void renameCurrent(String name) {
        if (!find(LockModeType.NONE).getName().equals(name)) {
            find(LockModeType.PESSIMISTIC_WRITE).rename(name, clock.instant());
        }
    }

    private Tenant find(LockModeType lock) {
        // A background job has no member, only the tenant it works for (TenantTransactionRunner)
        UUID tenantId = currentUser
                .member()
                .map(CurrentMember::tenantId)
                .or(TenantContext::currentTenant)
                .orElseThrow(() -> new CrmException(ErrorCode.TENANT_REQUIRED));
        return entityManager
                .createQuery(SELECT_CURRENT, Tenant.class)
                .setParameter("id", tenantId)
                .setLockMode(lock)
                .getResultStream()
                .findFirst()
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /** Business name, shown in the app and when switching business, with its time zone and currency. */
    public record TenantProfile(String name, String timeZone, String currency) {}
}
