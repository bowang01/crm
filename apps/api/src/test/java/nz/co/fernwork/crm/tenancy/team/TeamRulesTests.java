package nz.co.fernwork.crm.tenancy.team;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TeamRulesTests {

    @Test
    void aTeamWithActiveMembersButNoTeamRoleHasNoManager() {
        assertThat(TeamRules.noManager(3, 0)).isTrue();
        assertThat(TeamRules.noManager(3, 1)).isFalse();
    }

    @Test
    void anEmptyTeamIsNotMarked() {
        assertThat(TeamRules.noManager(0, 0)).isFalse();
    }
}
