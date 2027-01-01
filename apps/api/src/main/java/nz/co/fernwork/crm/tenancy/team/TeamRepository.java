package nz.co.fernwork.crm.tenancy.team;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface TeamRepository extends Repository<Team, UUID> {

    Team save(Team team);

    Optional<Team> findById(UUID id);

    /** Locked for a rename or a delete. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select team from Team team where team.id = :id")
    Optional<Team> findAndLockById(UUID id);

    /** Locked for share while a member joins it, so it is not deleted meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select team from Team team where team.id = :id")
    Optional<Team> findAndLockSharedById(UUID id);

    @Query("select count(team) > 0 from Team team where lower(team.name) = lower(:name)")
    boolean existsByName(String name);

    @Query("select count(team) > 0 from Team team where lower(team.name) = lower(:name) and team.id <> :id")
    boolean existsByNameOtherThan(String name, UUID id);

    void flush();
}
