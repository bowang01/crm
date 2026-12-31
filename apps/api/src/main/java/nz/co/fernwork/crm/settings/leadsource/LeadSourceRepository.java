package nz.co.fernwork.crm.settings.leadsource;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface LeadSourceRepository extends Repository<LeadSource, UUID> {

    LeadSource save(LeadSource row);

    Optional<LeadSource> findById(UUID id);

    /** Locked against new links while it is deleted ("Settings rows in use", docs/architecture.md). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select source from LeadSource source where source.id = :id")
    Optional<LeadSource> findAndLockById(UUID id);

    /** Compares with lower(), like the unique name index of V3. */
    @Query("select count(source) > 0 from LeadSource source where lower(source.name) = lower(:name)")
    boolean existsByName(String name);

    @Query("select count(source) > 0 from LeadSource source"
            + " where lower(source.name) = lower(:name) and source.id <> :id")
    boolean existsByNameOtherThan(String name, UUID id);

    /** Locked for share while a record links to it, so it is not deleted meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select source from LeadSource source where source.id = :id")
    Optional<LeadSource> findAndLockSharedById(UUID id);

    void flush();
}
