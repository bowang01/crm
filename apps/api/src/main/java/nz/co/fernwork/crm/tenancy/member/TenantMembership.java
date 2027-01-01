package nz.co.fernwork.crm.tenancy.member;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/** A user's place in one tenant: role, team and status. */
@Entity
@Table(name = "tenant_memberships")
public class TenantMembership extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "role_id", nullable = false)
    private UUID roleId;

    @Column(name = "team_id")
    private UUID teamId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private MembershipStatus status;

    @Column(name = "last_accessed_at")
    private Instant lastAccessedAt;

    /** False pauses automatic pool assignments to the member; nothing else changes. */
    @Column(name = "accepting_work", nullable = false)
    private boolean acceptingWork = true;

    protected TenantMembership() {}

    boolean isAcceptingWork() {
        return acceptingWork;
    }

    /** Pauses or resumes automatic pool assignments; enquiries assigned before stay. */
    void acceptWork(boolean accepting) {
        this.acceptingWork = accepting;
    }

    /** Whether the membership is an invitation that was not accepted yet (docs/adr/0022-member-invitations.md). */
    boolean isInvited() {
        return status == MembershipStatus.INVITED;
    }

    /** The first entry into the tenant accepts the invitation; any other status stays as it is. */
    void acceptInvitation() {
        if (status == MembershipStatus.INVITED) {
            status = MembershipStatus.ACTIVE;
        }
    }

    /** Takes back an invitation that was not accepted yet; CONFLICT for a member who already entered. */
    void cancelInvitation(Instant now) {
        requireInvited();
        markDeleted(now);
    }

    /** CONFLICT unless the membership is an invitation not accepted yet, the only one that can be resent or cancelled. */
    void requireInvited() {
        if (status != MembershipStatus.INVITED) {
            throw new CrmException(ErrorCode.CONFLICT, "The invitation was already accepted");
        }
    }

    MembershipStatus getStatus() {
        return status;
    }

    /**
     * Another team, or none. The records they own move along (MemberWorkListener); the team is checked and locked
     * before. Returns whether anything changed.
     */
    boolean changeTeam(Optional<UUID> newTeamId) {
        if (getTeamId().equals(newTeamId)) {
            return false;
        }
        this.teamId = newTeamId.orElse(null);
        return true;
    }

    /**
     * The member can no longer enter the tenant; their open work moves to a successor first (MembershipService).
     * CONFLICT unless they are active: an invitation is cancelled instead, and a deactivated member stays so.
     */
    void deactivate() {
        if (status != MembershipStatus.ACTIVE) {
            throw new CrmException(ErrorCode.CONFLICT, "Only an active member can be deactivated");
        }
        status = MembershipStatus.INACTIVE;
    }

    /**
     * Brings a deactivated member back with the role and team they had. The work that moved away stays with whoever
     * got it. CONFLICT unless the member is deactivated.
     */
    void reactivate() {
        if (status != MembershipStatus.INACTIVE) {
            throw new CrmException(ErrorCode.CONFLICT, "Only a deactivated member can be brought back");
        }
        status = MembershipStatus.ACTIVE;
    }

    /** Another role; who may give it is checked before (RoleChangeRule). Works from the member's next request. */
    void changeRole(UUID newRoleId) {
        this.roleId = newRoleId;
    }

    public UUID getUserId() {
        return userId;
    }

    UUID getRoleId() {
        return roleId;
    }

    public Optional<UUID> getTeamId() {
        return Optional.ofNullable(teamId);
    }

    TenantMembership(UUID userId, UUID roleId, UUID teamId, MembershipStatus status) {
        this.userId = userId;
        this.roleId = roleId;
        this.teamId = teamId;
        this.status = status;
    }
}
