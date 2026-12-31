package nz.co.fernwork.crm.calendar.connection;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.calendar.provider.CalendarProvider;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface CalendarConnectionRepository extends Repository<CalendarConnection, UUID> {

    CalendarConnection save(CalendarConnection connection);

    /** The member's own live connection, of either provider: a member has one (docs/adr/0018). */
    @Query("select c from CalendarConnection c where c.userId = :userId")
    Optional<CalendarConnection> findByUser(UUID userId);

    /** The same, locked: a refresh token is used once at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CalendarConnection c where c.userId = :userId")
    Optional<CalendarConnection> findAndLockByUser(UUID userId);

    /** The members of the tenant with a working connection to this provider. */
    @Query("select c.userId from CalendarConnection c where c.provider = :provider and c.status = :status")
    List<UUID> findUsersByProviderAndStatus(CalendarProvider provider, ConnectionStatus status);

    void flush();
}
