package nz.co.fernwork.crm.messaging.mailbox;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface MailboxConnectionRepository extends Repository<MailboxConnection, UUID> {

    MailboxConnection save(MailboxConnection connection);

    /** The tenant's live mailbox (one at most). */
    @Query("select c from MailboxConnection c")
    Optional<MailboxConnection> findCurrent();

    /** The same, locked: connecting, a sync and a disconnect change it one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from MailboxConnection c")
    Optional<MailboxConnection> findAndLockCurrent();

    void flush();
}
