package nz.co.fernwork.crm.messaging.message;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface SentMessageRepository extends Repository<SentMessage, UUID> {

    SentMessage save(SentMessage message);

    Optional<SentMessage> findById(UUID id);

    /** Links the messages of a won lead to its project, whoever sent them. Native. */
    @Modifying
    @Query(value = """
            update sent_messages set project_id = :projectId, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int linkToProject(UUID tenantId, UUID leadId, UUID projectId, Instant now);

    void flush();
}
