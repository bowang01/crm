package nz.co.fernwork.crm.tenancy.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class MembershipInvitationTests {

    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");

    private static TenantMembership membership(MembershipStatus status) {
        return new TenantMembership(UUID.randomUUID(), UUID.randomUUID(), null, status);
    }

    @Test
    void enteringTheBusinessAcceptsAnInvitation() {
        TenantMembership invited = membership(MembershipStatus.INVITED);

        invited.acceptInvitation();

        assertThat(invited.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(invited.isInvited()).isFalse();
    }

    @Test
    void enteringNeverBringsBackADeactivatedMember() {
        TenantMembership inactive = membership(MembershipStatus.INACTIVE);

        inactive.acceptInvitation();

        assertThat(inactive.getStatus()).isEqualTo(MembershipStatus.INACTIVE);
    }

    @Test
    void cancellingAnInvitationDeletesTheMembership() {
        TenantMembership invited = membership(MembershipStatus.INVITED);

        invited.cancelInvitation(NOW);

        assertThat(invited.getDeletedAt()).contains(NOW);
    }

    @Test
    void anAcceptedInvitationCannotBeCancelledOrResent() {
        for (MembershipStatus status : new MembershipStatus[] {MembershipStatus.ACTIVE, MembershipStatus.INACTIVE}) {
            TenantMembership member = membership(status);

            assertThatThrownBy(() -> member.cancelInvitation(NOW))
                    .isInstanceOfSatisfying(
                            CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
            assertThatThrownBy(member::requireInvited).isInstanceOf(CrmException.class);
            assertThat(member.getDeletedAt()).isEmpty();
        }
    }
}
