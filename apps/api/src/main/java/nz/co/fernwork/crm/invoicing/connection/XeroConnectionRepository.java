package nz.co.fernwork.crm.invoicing.connection;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface XeroConnectionRepository extends Repository<XeroConnection, UUID> {

    XeroConnection save(XeroConnection connection);

    /** The live connection of the current business. */
    @Query("select c from XeroConnection c")
    Optional<XeroConnection> findCurrent();

    /** The same, locked: a refresh token is used once at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from XeroConnection c")
    Optional<XeroConnection> findAndLockCurrent();

    void flush();
}
