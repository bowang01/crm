package nz.co.fernwork.crm.settings.enquirytype;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface EnquiryTypeRepository extends Repository<EnquiryType, UUID> {

    EnquiryType save(EnquiryType row);

    Optional<EnquiryType> findById(UUID id);

    /** Locked against new links while it is deleted ("Settings rows in use", docs/architecture.md). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select enquiryType from EnquiryType enquiryType where enquiryType.id = :id")
    Optional<EnquiryType> findAndLockById(UUID id);

    /** Compares with lower(), like the unique name index of V3. */
    @Query("select count(enquiryType) > 0 from EnquiryType enquiryType where lower(enquiryType.name) = lower(:name)")
    boolean existsByName(String name);

    @Query("select count(enquiryType) > 0 from EnquiryType enquiryType"
            + " where lower(enquiryType.name) = lower(:name) and enquiryType.id <> :id")
    boolean existsByNameOtherThan(String name, UUID id);

    /** Locked for share while a record links to it, so it is not deleted meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select enquiryType from EnquiryType enquiryType where enquiryType.id = :id")
    Optional<EnquiryType> findAndLockSharedById(UUID id);

    /** A shown type by name, case ignored, locked for share like findAndLockSharedById. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select enquiryType from EnquiryType enquiryType"
            + " where lower(enquiryType.name) = lower(:name) and enquiryType.active = true")
    Optional<EnquiryType> findAndLockSharedShownByName(String name);

    void flush();
}
