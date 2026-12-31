package nz.co.fernwork.crm.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CurrentMemberTests {

    private static final UUID ME = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();
    private static final Set<Permission> NONE = Set.of();

    private static CurrentMember member(AccessScope createScope, Optional<UUID> team) {
        return new CurrentMember(
                ME,
                UUID.randomUUID(),
                UUID.randomUUID(),
                false,
                AccessScope.OWN,
                createScope,
                HandOverScope.NONE,
                NONE,
                team);
    }

    private static CurrentMember handingOver(HandOverScope handOverScope, Optional<UUID> team) {
        return new CurrentMember(
                ME,
                UUID.randomUUID(),
                UUID.randomUUID(),
                false,
                AccessScope.OWN,
                AccessScope.OWN,
                handOverScope,
                NONE,
                team);
    }

    @Test
    void ownReachIsOnlyThemselves() {
        CurrentMember member = member(AccessScope.OWN, Optional.of(TEAM));

        assertThat(member.mayCreateFor(ME, Optional.of(TEAM))).isTrue();
        assertThat(member.mayCreateFor(UUID.randomUUID(), Optional.of(TEAM))).isFalse();
    }

    @Test
    void teamReachIsTheirTeamAndWithoutATeamOnlyThemselves() {
        assertThat(member(AccessScope.TEAM, Optional.of(TEAM)).mayCreateFor(UUID.randomUUID(), Optional.of(TEAM)))
                .isTrue();
        assertThat(member(AccessScope.TEAM, Optional.of(TEAM))
                        .mayCreateFor(UUID.randomUUID(), Optional.of(UUID.randomUUID())))
                .isFalse();
        assertThat(member(AccessScope.TEAM, Optional.empty()).mayCreateFor(UUID.randomUUID(), Optional.empty()))
                .isFalse();
        assertThat(member(AccessScope.TEAM, Optional.empty()).mayCreateFor(ME, Optional.empty()))
                .isTrue();
    }

    @Test
    void allReachIsAnybody() {
        assertThat(member(AccessScope.ALL, Optional.empty()).mayCreateFor(UUID.randomUUID(), Optional.empty()))
                .isTrue();
    }

    @Test
    void handOverNoneIsNobody() {
        CurrentMember member = handingOver(HandOverScope.NONE, Optional.of(TEAM));

        assertThat(member.mayHandOverTo(UUID.randomUUID(), Optional.of(TEAM))).isFalse();
        assertThat(member.mayHandOverTo(ME, Optional.of(TEAM))).isFalse();
    }

    @Test
    void handOverTeamIsTheirTeamAndWithoutATeamOnlyThemselves() {
        assertThat(handingOver(HandOverScope.TEAM, Optional.of(TEAM))
                        .mayHandOverTo(UUID.randomUUID(), Optional.of(TEAM)))
                .isTrue();
        assertThat(handingOver(HandOverScope.TEAM, Optional.of(TEAM))
                        .mayHandOverTo(UUID.randomUUID(), Optional.of(UUID.randomUUID())))
                .isFalse();
        assertThat(handingOver(HandOverScope.TEAM, Optional.empty()).mayHandOverTo(UUID.randomUUID(), Optional.empty()))
                .isFalse();
        assertThat(handingOver(HandOverScope.TEAM, Optional.empty()).mayHandOverTo(ME, Optional.empty()))
                .isTrue();
    }

    @Test
    void handOverAllIsAnybody() {
        assertThat(handingOver(HandOverScope.ALL, Optional.empty())
                        .mayHandOverTo(UUID.randomUUID(), Optional.of(UUID.randomUUID())))
                .isTrue();
    }

    @Test
    void anAdminReachesAnybodyWhateverTheScopes() {
        CurrentMember admin = new CurrentMember(
                ME,
                UUID.randomUUID(),
                UUID.randomUUID(),
                true,
                AccessScope.OWN,
                AccessScope.OWN,
                HandOverScope.NONE,
                NONE,
                Optional.empty());

        assertThat(admin.mayCreateFor(UUID.randomUUID(), Optional.empty())).isTrue();
        assertThat(admin.mayHandOverTo(UUID.randomUUID(), Optional.empty())).isTrue();
    }

    private static CurrentMember withPermissions(boolean admin, Set<Permission> permissions) {
        return new CurrentMember(
                ME,
                UUID.randomUUID(),
                UUID.randomUUID(),
                admin,
                AccessScope.OWN,
                AccessScope.OWN,
                HandOverScope.NONE,
                permissions,
                Optional.empty());
    }

    @Test
    void aFeatureBlockNeedsItsPermission() {
        CurrentMember member = withPermissions(false, EnumSet.of(Permission.DELETE_RECORDS));

        assertThat(member.may(Permission.DELETE_RECORDS)).isTrue();
        assertThat(member.may(Permission.USE_POOL)).isFalse();
        assertThat(withPermissions(false, NONE).may(Permission.DELETE_RECORDS)).isFalse();
    }

    @Test
    void anAdminMayUseEveryFeatureBlockWithoutPermissions() {
        CurrentMember admin = withPermissions(true, NONE);

        for (Permission permission : Permission.values()) {
            assertThat(admin.may(permission)).isTrue();
        }
    }
}
