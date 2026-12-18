package nz.co.fernwork.crm.settings.serviceitem;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ServiceItemRepository extends Repository<ServiceItem, UUID> {

    ServiceItem save(ServiceItem row);

    Optional<ServiceItem> findById(UUID id);

    /** Locked against new links while it is deleted ("Settings rows in use", docs/architecture.md). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select service from ServiceItem service where service.id = :id")
    Optional<ServiceItem> findAndLockById(UUID id);

    /** Locked for share while a standard quote links to them, so none is deleted meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select service from ServiceItem service where service.id in :ids order by service.id")
    List<ServiceItem> findAndLockSharedByIds(Collection<UUID> ids);

    /** Compares with lower(), like the unique name index of V3. */
    @Query("select count(service) > 0 from ServiceItem service where lower(service.name) = lower(:name)")
    boolean existsByName(String name);

    @Query("select count(service) > 0 from ServiceItem service"
            + " where lower(service.name) = lower(:name) and service.id <> :id")
    boolean existsByNameOtherThan(String name, UUID id);

    void flush();
}
