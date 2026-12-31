package nz.co.fernwork.crm.settings.quotepackage;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface QuotePackageRepository extends Repository<QuotePackage, UUID> {

    QuotePackage save(QuotePackage row);

    /** Locked while its lines are replaced or deleted; before the services (docs/architecture.md). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select quotePackage from QuotePackage quotePackage where quotePackage.id = :id")
    Optional<QuotePackage> findAndLockById(UUID id);

    /** Compares with lower(), like the unique name index of V3. */
    @Query("select count(quotePackage) > 0 from QuotePackage quotePackage"
            + " where lower(quotePackage.name) = lower(:name)")
    boolean existsByName(String name);

    @Query("select count(quotePackage) > 0 from QuotePackage quotePackage"
            + " where lower(quotePackage.name) = lower(:name) and quotePackage.id <> :id")
    boolean existsByNameOtherThan(String name, UUID id);

    void flush();
}
