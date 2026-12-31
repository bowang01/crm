package nz.co.fernwork.crm.messaging.signature;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface SignatureImageRepository extends Repository<SignatureImage, UUID> {

    SignatureImage save(SignatureImage image);

    /** The member's live pictures, oldest first. */
    @Query("select image from SignatureImage image where image.userId = :userId order by image.createdAt, image.id")
    List<SignatureImage> findByUser(UUID userId);

    /** One picture of the member; somebody else's is not found. */
    @Query("select image from SignatureImage image where image.id = :id and image.userId = :userId")
    Optional<SignatureImage> findOfUser(UUID id, UUID userId);

    /** The member's pictures among these ids. */
    @Query("select image from SignatureImage image where image.userId = :userId and image.id in :ids")
    List<SignatureImage> findOfUser(UUID userId, Collection<UUID> ids);

    void flush();
}
