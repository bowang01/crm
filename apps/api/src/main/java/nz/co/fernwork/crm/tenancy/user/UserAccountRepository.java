package nz.co.fernwork.crm.tenancy.user;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;

interface UserAccountRepository extends Repository<UserAccount, UUID> {

    UserAccount save(UserAccount user);

    Optional<UserAccount> findById(UUID id);

    @Query("select u from UserAccount u where lower(u.email) = lower(:email) and u.deletedAt is null")
    Optional<UserAccount> findByEmail(String email);

    /** Locked while a reset link is made or used, so two requests at once cannot both make one (docs/adr/0023). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserAccount u where lower(u.email) = lower(:email) and u.deletedAt is null")
    Optional<UserAccount> findAndLockByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserAccount u where u.id = :id")
    Optional<UserAccount> findAndLockById(UUID id);

    @Query("select count(u) > 0 from UserAccount u where u.id = :id and u.active and u.deletedAt is null")
    boolean isActive(UUID id);

    /** Active, not deleted and a platform admin; checked on every request to the platform area. */
    @Query("""
            select count(u) > 0 from UserAccount u
            where u.id = :id and u.platformAdmin and u.active and u.deletedAt is null
            """)
    boolean isPlatformAdmin(UUID id);

    /** A platform admin who can sign in: active, not deleted, with a password. */
    @Query("""
            select count(u) > 0 from UserAccount u
            where u.platformAdmin and u.active and u.deletedAt is null and u.passwordHash is not null
            """)
    boolean existsPlatformAdmin();

    /** Deleted users too: the unique index on lower(email) covers every row. */
    @Query("select count(u) > 0 from UserAccount u where lower(u.email) = lower(:email)")
    boolean existsAnyByEmail(String email);

    /**
     * Counts a sign-in attempt before the password is checked, in one short statement, so parallel
     * attempts cannot pass the limit. The attempt that reaches the limit also sets the lockout, which
     * a correct password clears again. An expired lockout starts the count again. Returns 0 when the
     * user is locked.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update UserAccount u set
                u.accessFailedCount = case when u.lockoutEnd <= :now then 1 else u.accessFailedCount + 1 end,
                u.lockoutEnd = case
                    when u.lockoutEnd <= :now then null
                    when u.accessFailedCount + 1 >= :maxAttempts then :lockedUntil
                    else u.lockoutEnd end,
                u.updatedAt = :now,
                u.version = u.version + 1
            where u.id = :id
              and ((u.lockoutEnd is null and u.accessFailedCount < :maxAttempts) or u.lockoutEnd <= :now)
            """)
    int claimSignInAttempt(UUID id, Instant now, Instant lockedUntil, int maxAttempts);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update UserAccount u set
                u.accessFailedCount = 0, u.lockoutEnd = null, u.lastLoginAt = :now, u.updatedAt = :now,
                u.version = u.version + 1
            where u.id = :id
            """)
    int recordSuccessfulSignIn(UUID id, Instant now);
}
