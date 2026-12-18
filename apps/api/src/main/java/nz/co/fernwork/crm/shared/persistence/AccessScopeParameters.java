package nz.co.fernwork.crm.shared.persistence;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;

/**
 * The values of the access-scope filter of {@link OwnedEntity}, from the member bound to the request.
 *
 * <ul>
 *   <li>ALL: every record of the tenant
 *   <li>TEAM: records of the member's team, and their own; without a team only their own
 *   <li>OWN: their own records
 * </ul>
 *
 * Records without an owner (Enquiry only customers) pass for everybody. Work without a member, such as
 * tenant provisioning or a background job inside {@link TenantTransactionRunner}, sees the whole tenant;
 * the tenant condition still applies. A member bound for another tenant than the one of the session (the
 * tenancy module working in another tenant during a request) counts as no member, so their scope is never
 * applied to rows of a tenant they are not in.
 */
public final class AccessScopeParameters {

    /** Matches no user or team: the ids are never generated. */
    static final UUID NOBODY = new UUID(0L, 0L);

    private AccessScopeParameters() {}

    /** The bound member, when they belong to the tenant the Hibernate session works in. */
    static Optional<CurrentMember> memberOfCurrentTenant() {
        Optional<UUID> tenant = TenantContext.currentTenant();
        return CurrentUser.boundMember().filter(member -> tenant.equals(Optional.of(member.tenantId())));
    }

    public static final class All implements Supplier<Boolean> {
        @Override
        public Boolean get() {
            return memberOfCurrentTenant()
                    .map(member -> member.scope() == AccessScope.ALL)
                    .orElse(true);
        }
    }

    public static final class UserId implements Supplier<UUID> {
        @Override
        public UUID get() {
            return memberOfCurrentTenant().map(CurrentMember::userId).orElse(NOBODY);
        }
    }

    public static final class TeamId implements Supplier<UUID> {
        @Override
        public UUID get() {
            return memberOfCurrentTenant()
                    .filter(current -> current.scope() == AccessScope.TEAM)
                    .flatMap(CurrentMember::teamId)
                    .orElse(NOBODY);
        }
    }
}
