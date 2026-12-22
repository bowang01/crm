package nz.co.fernwork.crm.delivery.review;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ReviewRepository extends Repository<Review, UUID> {

    Review save(Review review);

    /** The review of a project, read without a lock. Access is checked through the project by the caller. */
    @Query("select review from Review review where review.projectId = :projectId")
    Optional<Review> findByProject(UUID projectId);

    /** A plain read, for showing the page: it takes no lock. */
    @Query("select review from Review review where review.id = :id")
    Optional<Review> findOne(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select review from Review review where review.id = :id")
    Optional<Review> findAndLockById(UUID id);

    void flush();
}
