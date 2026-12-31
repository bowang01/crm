package nz.co.fernwork.crm.pool.meta;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface MetaPageRepository extends Repository<MetaPage, UUID> {

    MetaPage save(MetaPage page);

    /** The live Pages of the current business, by name. */
    @Query("select p from MetaPage p order by lower(p.pageName), p.id")
    List<MetaPage> findCurrent();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from MetaPage p order by p.id")
    List<MetaPage> findAndLockCurrent();

    /** A query, not find(): the soft-delete filter applies to queries only. */
    @Query("select p from MetaPage p where p.id = :id")
    Optional<MetaPage> findLiveById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from MetaPage p where p.id = :id")
    Optional<MetaPage> findAndLockById(UUID id);

    void flush();
}
