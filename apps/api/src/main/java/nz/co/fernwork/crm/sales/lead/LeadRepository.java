package nz.co.fernwork.crm.sales.lead;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface LeadRepository extends Repository<Lead, UUID> {

    Lead save(Lead lead);

    /**
     * The customer of a lead within the access scope, read without loading the lead: its customer is locked
     * first, then the lead is loaded once, with its lock, so no stale copy is kept.
     */
    @Query("select lead.customerId from Lead lead where lead.id = :id")
    Optional<UUID> findCustomerId(UUID id);

    /** The lead locked for the change, within the access scope. Always after its customer. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select lead from Lead lead where lead.id = :id")
    Optional<Lead> findAndLockById(UUID id);

    /** The owner of a lead, within the access scope (no scope applies without a member). */
    @Query("select lead.ownerId from Lead lead where lead.id = :id")
    Optional<UUID> findOwnerId(UUID id);

    void flush();
}
