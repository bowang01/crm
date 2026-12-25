package nz.co.fernwork.crm.tenancy.spi;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.AccessScope;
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

    /** acceptingWork false: the member has paused automatic pool assignments. */
    public record ActiveMember(UUID userId, Optional<UUID> teamId, boolean acceptingWork) {}

    public record CampaignOwner(UUID userId, String email, Optional<UUID> teamId, AccessScope scope) {
        public boolean mayOpen(Optional<UUID> ownerId, Optional<UUID> team) {
            return scope == AccessScope.ALL
                    || ownerId.isEmpty()
                    || ownerId.get().equals(userId)
                    || (scope == AccessScope.TEAM && teamId.isPresent() && teamId.equals(team));
        }
    }

    @Transactional(readOnly = true)
    public Optional<CampaignOwner> findCampaignOwner(UUID userId) {
        return memberQueries.campaignOwner(userId);
    }

    /**
     * An active member with what decides which records they may open: their scope (admins have ALL) and
     * team. Read only, no lock.
     */
    public record MemberAccess(UUID userId, String name, Optional<UUID> teamId, AccessScope scope) {

        /**
         * Whether a record with this owner and team passes the member's access scope: ALL sees everything,
         * a record without an owner is open to everybody, TEAM adds the records of their team (their own
         * included), OWN only their own (docs/domain-model.md, "Data access scope").
         */
        public boolean mayOpen(Optional<UUID> ownerId, Optional<UUID> ownerTeamId) {
            return scope == AccessScope.ALL
                    || ownerId.isEmpty()
                    || ownerId.get().equals(userId)
                    || (scope == AccessScope.TEAM && teamId.isPresent() && teamId.equals(ownerTeamId));
        }
    }

    /** The active members who may manage settings, admins included: who is told about trouble with an integration. */
    @Transactional(readOnly = true)
    public List<UUID> listSettingsManagers() {
        return memberQueries.settingsManagerIds();
    }

    /** The active member with this user id and their access; empty for anybody else. */
    @Transactional(readOnly = true)
    public Optional<MemberAccess> findActiveAccess(UUID userId) {
        return memberQueries.findAccess(userId).map(MemberLookupService::toAccess);
    }

    /** Active members with their access, sorted by name, matching part of q; at most limit. */
    @Transactional(readOnly = true)
    public List<MemberAccess> listActiveAccess(Optional<String> q, int limit) {
        return memberQueries.listAccess(q, limit).stream()
                .map(MemberLookupService::toAccess)
                .toList();
    }

    private static MemberAccess toAccess(MemberQueries.MemberAccessRow row) {
        return new MemberAccess(row.userId(), row.name(), row.teamId(), row.scope());
    }
}
