package nz.co.fernwork.crm.tenancy.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UserTokenTests {

    private static final Instant NOW = Instant.parse("2026-12-25T01:00:00Z");

    @Test
    void aSetupLinkWorksForSevenDays() {
        UserToken link = UserToken.accountSetup(UUID.randomUUID(), "token", NOW);

        assertTrue(link.usable(NOW.plus(UserToken.ACCOUNT_SETUP_VALID_FOR).minusSeconds(1)));
        assertFalse(link.usable(NOW.plus(UserToken.ACCOUNT_SETUP_VALID_FOR)));
    }

    @Test
    void anEndedLinkNoLongerWorks() {
        UserToken link = UserToken.accountSetup(UUID.randomUUID(), "token", NOW);

        link.end(NOW.plusSeconds(60));

        assertFalse(link.usable(NOW.plusSeconds(61)));
    }

    @Test
    void onlyTheHashOfTheTokenIsKept() {
        assertEquals(UserToken.hash("token"), UserToken.hash("token"));
        assertNotEquals("token", UserToken.hash("token"));
        assertNotEquals(UserToken.hash("token"), UserToken.hash("other"));
    }
}
