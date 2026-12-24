package nz.co.fernwork.crm.shared.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AccessScopeParametersTests {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();

    @AfterEach
    void clear() {
        TenantContext.clear();
        CurrentUser.clear();
    }

    private static void bind(UUID sessionTenant, AccessScope scope, Optional<UUID> team) {
        TenantContext.bind(sessionTenant);
        CurrentMember member = new CurrentMember(
                USER,
                TENANT,
                UUID.randomUUID(),
                false,
                scope,
                scope,
                HandOverScope.NONE,
                new CurrentMember.RoleSwitches(false, false, false, false, false, false, false, false, false),
                team);
        CurrentUser.bind(USER, Optional.of(member));
    }

    @Test
    void aTeamScopeUsesTheMemberAndTheirTeam() {
        bind(TENANT, AccessScope.TEAM, Optional.of(TEAM));

        assertThat(new AccessScopeParameters.All().get()).isFalse();
        assertThat(new AccessScopeParameters.UserId().get()).isEqualTo(USER);
        assertThat(new AccessScopeParameters.TeamId().get()).isEqualTo(TEAM);
    }

    @Test
    void anOwnScopeIgnoresTheTeam() {
        bind(TENANT, AccessScope.OWN, Optional.of(TEAM));

        assertThat(new AccessScopeParameters.TeamId().get()).isEqualTo(AccessScopeParameters.NOBODY);
    }

    @Test
    void workWithoutAMemberSeesTheWholeTenant() {
        TenantContext.bind(TENANT);

        assertThat(new AccessScopeParameters.All().get()).isTrue();
        assertThat(new AccessScopeParameters.UserId().get()).isEqualTo(AccessScopeParameters.NOBODY);
    }

    @Test
    void aMemberOfAnotherTenantIsNotApplied() {
        bind(UUID.randomUUID(), AccessScope.OWN, Optional.empty());

        assertThat(new AccessScopeParameters.All().get()).isTrue();
        assertThat(new AccessScopeParameters.UserId().get()).isEqualTo(AccessScopeParameters.NOBODY);
    }
}
