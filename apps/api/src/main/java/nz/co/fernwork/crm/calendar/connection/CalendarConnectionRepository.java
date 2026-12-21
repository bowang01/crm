package nz.co.fernwork.crm.calendar.connection;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface CalendarConnectionRepository extends Repository<CalendarConnection, UUID> {

    CalendarConnection save(CalendarConnection connection);

    /** The member's own live connection. */
    @Query("select c from CalendarConnection c where c.userId = :userId and c.provider = :provider")
    Optional<CalendarConnection> findByUser(UUID userId, CalendarProvider provider);

    /** The same, locked: a refresh token is used once at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CalendarConnection c where c.userId = :userId and c.provider = :provider")
    Optional<CalendarConnection> findAndLockByUser(UUID userId, CalendarProvider provider);

    void flush();
}
