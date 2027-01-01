package nz.co.fernwork.crm.tenancy.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class MembershipLifecycleTests {

    private static final UUID TEAM = UUID.randomUUID();

    private static TenantMembership membership(MembershipStatus status, UUID teamId) {
        return new TenantMembership(UUID.randomUUID(), UUID.randomUUID(), teamId, status);
    }

    private static void conflicts(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test
    void aDeactivatedMemberComesBackActive() {
        TenantMembership member = membership(MembershipStatus.ACTIVE, TEAM);

        member.deactivate();
        assertThat(member.getStatus()).isEqualTo(MembershipStatus.INACTIVE);

        member.reactivate();
        assertThat(member.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(member.getTeamId()).contains(TEAM);
    }

    @Test
    void onlyAnActiveMemberIsDeactivated() {
        conflicts(membership(MembershipStatus.INVITED, null)::deactivate);
        conflicts(membership(MembershipStatus.INACTIVE, null)::deactivate);
    }

    @Test
    void onlyADeactivatedMemberIsBroughtBack() {
        conflicts(membership(MembershipStatus.ACTIVE, null)::reactivate);
        conflicts(membership(MembershipStatus.INVITED, null)::reactivate);
    }

    @Test
    void changingTheTeamTellsWhetherAnythingChanged() {
        TenantMembership member = membership(MembershipStatus.ACTIVE, null);

        assertThat(member.changeTeam(Optional.empty())).isFalse();
        assertThat(member.changeTeam(Optional.of(TEAM))).isTrue();
        assertThat(member.getTeamId()).contains(TEAM);
        assertThat(member.changeTeam(Optional.of(TEAM))).isFalse();
        assertThat(member.changeTeam(Optional.empty())).isTrue();
        assertThat(member.getTeamId()).isEmpty();
    }
}
