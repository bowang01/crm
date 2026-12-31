package nz.co.fernwork.crm.messaging.signature;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface EmailSignatureRepository extends Repository<EmailSignature, UUID> {

    EmailSignature save(EmailSignature signature);

    @Query("select signature from EmailSignature signature where signature.userId = :userId")
    Optional<EmailSignature> findByUser(UUID userId);

    void flush();
}
