package nz.co.fernwork.crm.tenancy.spi;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.tenancy.member.MemberQueries;
import nz.co.fernwork.crm.tenancy.member.MembershipService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Members of the current tenant, for other modules that set the owner of a record. */
@Service
public class MemberLookupService {

    private final MembershipService membershipService;
    private final MemberQueries memberQueries;

    MemberLookupService(MembershipService membershipService, MemberQueries memberQueries) {
        this.membershipService = membershipService;
        this.memberQueries = memberQueries;
    }

    /**
     * The active member with this user id, with their team; empty for anybody else. Their membership is
     * locked for share in the caller's transaction, so deactivating them or changing their team (which
     * move the records they own) waits until the new record is written (docs/architecture.md).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ActiveMember> lockActiveMember(UUID userId) {
        return membershipService.lockActiveMembership(userId).flatMap(membership -> memberQueries.findActive(userId));
    }

    public record ActiveMember(UUID userId, Optional<UUID> teamId) {}
}
