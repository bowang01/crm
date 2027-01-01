package nz.co.fernwork.crm.tenancy.user;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface UserTokenRepository extends Repository<UserToken, UUID> {

    UserToken save(UserToken token);

    /**
     * Whose link it is, not locked, to lock the account first (lock order: account, then token). Only the id, so no
     * token is loaded before it is locked.
     */
    @Query("select token.userId from UserToken token where token.tokenHash = :tokenHash")
    Optional<UUID> findUserIdByHash(String tokenHash);

    /** Locked, so two uses of the same link at once cannot both set a password. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select token from UserToken token where token.tokenHash = :tokenHash")
    Optional<UserToken> findAndLockByHash(String tokenHash);

    @Query("""
            select token from UserToken token
            where token.userId = :userId and token.purpose = :purpose and token.usedAt is null
            """)
    List<UserToken> findOpen(UUID userId, UserTokenPurpose purpose);
}
