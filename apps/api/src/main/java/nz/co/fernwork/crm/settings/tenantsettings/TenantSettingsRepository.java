package nz.co.fernwork.crm.settings.tenantsettings;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface TenantSettingsRepository extends Repository<TenantSettings, UUID> {

    TenantSettings save(TenantSettings settings);

    void flush();

    /** The one row of the current tenant; the tenant condition picks it. */
    @Query("select settings from TenantSettings settings")
    Optional<TenantSettings> findCurrent();

    /** Read from the database every time, also when the row is already loaded in this transaction. */
    @Query("select settings.newCustomerStageId from TenantSettings settings")
    Optional<UUID> findNewCustomerStageId();

    /** Read from the database every time, like findNewCustomerStageId. */
    @Query("select settings.wonCustomerStageId from TenantSettings settings")
    Optional<UUID> findWonCustomerStageId();

    /** Read from the database every time, like findNewCustomerStageId. */
    @Query("select settings.reviewAutoRequest from TenantSettings settings")
    Optional<Boolean> findReviewAutoRequest();

    /** Read from the database every time, like findNewCustomerStageId. */
    @Query("select settings.gstRegistered from TenantSettings settings")
    Optional<Boolean> findGstRegistered();

    /** The row of the current tenant, locked for the change. Always the last lock of a transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select settings from TenantSettings settings")
    Optional<TenantSettings> findAndLockCurrent();
}
