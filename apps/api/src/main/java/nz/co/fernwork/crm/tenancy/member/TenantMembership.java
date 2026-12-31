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
