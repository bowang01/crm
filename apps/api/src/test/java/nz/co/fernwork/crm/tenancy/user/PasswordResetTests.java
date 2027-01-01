package nz.co.fernwork.crm.tenancy.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PasswordResetTests {

    private static final Instant NOW = Instant.parse("2027-01-01T01:00:00Z");

    @Test
    void aResetLinkWorksForOneHour() {
        UserToken link = UserToken.passwordReset(UUID.randomUUID(), "token", NOW);

        assertThat(link.getPurpose()).isEqualTo(UserTokenPurpose.RESET_PASSWORD);
        assertThat(link.usable(NOW.plusSeconds(3599))).isTrue();
        assertThat(link.usable(NOW.plusSeconds(3600))).isFalse();
    }

    @Test
    void anAccountGetsAtMostOneLinkAMinute() {
        assertThat(PasswordResetService.tooSoon(Optional.empty(), NOW)).isFalse();
        assertThat(PasswordResetService.tooSoon(Optional.of(NOW.minusSeconds(59)), NOW))
                .isTrue();
        assertThat(PasswordResetService.tooSoon(Optional.of(NOW.minusSeconds(60)), NOW))
                .isFalse();
    }

    @Test
    void aNewPasswordEndsTheLockout() {
        UserAccount user = new UserAccount("pat@example.co.nz", "Pat", "old-hash", NOW);

        user.resetPassword("new-hash", NOW);

        assertThat(user.getPasswordHash()).contains("new-hash");
        assertThat(user.canSignIn()).isTrue();
    }

    @Test
    void theEmailCarriesTheTokenAfterTheHashSign() {
        PasswordResetEmail email = PasswordResetEmail.of("Pat", "https://crm.example.nz", "abc123");

        assertThat(email.body()).contains("https://crm.example.nz/reset-password#abc123");
        assertThat(email.html()).contains("https://crm.example.nz/reset-password#abc123");
        assertThat(email.body()).contains("1 hour");
    }
}
