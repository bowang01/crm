package nz.co.fernwork.crm.tenancy.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.tenancy.platform.PlatformAdminBootstrap.ExistingUser;
import nz.co.fernwork.crm.tenancy.platform.PlatformAdminBootstrap.Step;
import org.junit.jupiter.api.Test;

class PlatformAdminBootstrapTests {

    private static final String EMAIL = "admin@example.com";

    @Test
    void theSettingsAreIgnoredOnceAPlatformAdminExists() {
        assertEquals(Step.NOTHING, PlatformAdminBootstrap.step(true, EMAIL, Optional.empty()));
    }

    @Test
    void withoutAnEmailNobodyIsMade() {
        assertEquals(Step.NOT_CONFIGURED, PlatformAdminBootstrap.step(false, "", Optional.empty()));
    }

    @Test
    void aNewEmailMakesANewUser() {
        assertEquals(Step.CREATE_USER, PlatformAdminBootstrap.step(false, EMAIL, Optional.empty()));
    }

    @Test
    void anExistingUserKeepsTheirPasswordOrGetsTheStartOne() {
        assertEquals(Step.GRANT_EXISTING_USER, step(new ExistingUser(UUID.randomUUID(), true, true)));
        assertEquals(Step.SET_PASSWORD_AND_GRANT, step(new ExistingUser(UUID.randomUUID(), true, false)));
    }

    @Test
    void aDeactivatedUserIsNotMadeAnAdminWhoCannotSignIn() {
        assertEquals(Step.REFUSE_INACTIVE_USER, step(new ExistingUser(UUID.randomUUID(), false, true)));
    }

    private static Step step(ExistingUser user) {
        return PlatformAdminBootstrap.step(false, EMAIL, Optional.of(user));
    }
}
