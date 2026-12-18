package nz.co.fernwork.crm.tenancy.member;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Manages the memberships of the current tenant. Sprint 1 adds inviting, changing and deactivating. */
@Service
public class MembershipService {

    private final MembershipRepository membershipRepository;
    private final Clock clock;

    MembershipService(MembershipRepository membershipRepository, Clock clock) {
        this.membershipRepository = membershipRepository;
        this.clock = clock;
    }

    @Transactional
    public UUID addMember(UUID userId, UUID roleId, Optional<UUID> teamId, MembershipStatus status) {
        return membershipRepository
                .save(new TenantMembership(userId, roleId, teamId.orElse(null), status))
                .getId();
    }

    /** The active membership of the user, locked for share (docs/architecture.md, "Records of one customer"). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<TenantMembership> lockActiveMembership(UUID userId) {
        return membershipRepository.findAndLockSharedByUserId(userId, MembershipStatus.ACTIVE);
    }

    /** Remembers when the user last entered the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordTenantEntered(UUID userId, UUID tenantId) {
        membershipRepository.recordTenantEntered(userId, tenantId, clock.instant());
    }
}
