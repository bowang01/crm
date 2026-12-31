package nz.co.fernwork.crm.campaigns.segment;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface SegmentRepository extends Repository<Segment, UUID> {

    Segment save(Segment segment);

    Optional<Segment> findById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Segment s where s.id = :id")
    Optional<Segment> lock(UUID id);

    /** Compares with lower(), like the unique name index of V10. */
    @Query("select count(s) > 0 from Segment s where lower(s.name) = lower(:name)")
    boolean existsByName(String name);

    @Query("select count(s) > 0 from Segment s where lower(s.name) = lower(:name) and s.id <> :id")
    boolean existsByNameOtherThan(String name, UUID id);

    void flush();
}
