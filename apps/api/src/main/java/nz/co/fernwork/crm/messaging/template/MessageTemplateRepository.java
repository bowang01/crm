package nz.co.fernwork.crm.messaging.template;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface MessageTemplateRepository extends Repository<MessageTemplate, UUID> {

    MessageTemplate save(MessageTemplate row);

    Optional<MessageTemplate> findById(UUID id);

    /** Compares with lower(), like the unique name index of V7. */
    @Query("select count(t) > 0 from MessageTemplate t where t.channel = :channel and lower(t.name) = lower(:name)")
    boolean existsByName(MessageChannel channel, String name);

    @Query("select count(t) > 0 from MessageTemplate t"
            + " where t.channel = :channel and lower(t.name) = lower(:name) and t.id <> :id")
    boolean existsByNameOtherThan(MessageChannel channel, String name, UUID id);

    void flush();
}
