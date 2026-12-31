package nz.co.fernwork.crm.tenancy.platform;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.tenancy.user.AccountSetupService;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Makes the first platform admin at start from crm.platform-admin.* (docs/adr/0017), only while there is no
 * platform admin at all. An existing user with that email is made platform admin and keeps their password.
 * Logs no email or name (Privacy Act).
 */
@Component
@Order(100)
class PlatformAdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformAdminBootstrap.class);

    /** What the start does. */
    enum Step {
        /** A platform admin who can sign in exists: the settings are ignored. */
        NOTHING,
        /** No platform admin and no email set: nobody can open businesses yet. */
        NOT_CONFIGURED,
        /** The user with that email is deactivated: the start stops rather than make an admin who cannot sign in. */
        REFUSE_INACTIVE_USER,
        /** The user keeps their password. */
        GRANT_EXISTING_USER,
        /** A user who never chose a password (an unused set-up link) gets the one from the start settings. */
        SET_PASSWORD_AND_GRANT,
        CREATE_USER
    }

    /** The user who already has the email of the start settings. */
    record ExistingUser(UUID id, boolean active, boolean hasPassword) {}

    private final UserAccountService userAccountService;
    private final PlatformAuditService platformAuditService;
    private final TransactionTemplate transactionTemplate;
    private final String email;
    private final String name;
    private final String password;

    PlatformAdminBootstrap(
            UserAccountService userAccountService,
            PlatformAuditService platformAuditService,
            TransactionTemplate transactionTemplate,
            @Value("${crm.platform-admin.email:}") String email,
            @Value("${crm.platform-admin.name:}") String name,
            @Value("${crm.platform-admin.password:}") String password) {
        this.userAccountService = userAccountService;
        this.platformAuditService = platformAuditService;
        this.transactionTemplate = transactionTemplate;
        this.email = email.strip();
        this.name = name.strip();
        this.password = password;
    }

    static Step step(boolean platformAdminExists, String email, Optional<ExistingUser> existingUser) {
        if (platformAdminExists) {
            return Step.NOTHING;
        }
        if (email.isEmpty()) {
            return Step.NOT_CONFIGURED;
        }
        if (existingUser.isEmpty()) {
            return Step.CREATE_USER;
        }
        if (!existingUser.get().active()) {
            return Step.REFUSE_INACTIVE_USER;
        }
        return existingUser.get().hasPassword() ? Step.GRANT_EXISTING_USER : Step.SET_PASSWORD_AND_GRANT;
    }

    @Override
    public void run(ApplicationArguments args) {
        transactionTemplate.executeWithoutResult(status -> {
            boolean exists = userAccountService.existsPlatformAdmin();
            Optional<ExistingUser> existingUser = exists || email.isEmpty()
                    ? Optional.empty()
                    : userAccountService
                            .findIdByEmail(email)
                            .map(id -> new ExistingUser(
                                    id, userAccountService.isActive(id), userAccountService.hasPassword(id)));
            switch (step(exists, email, existingUser)) {
                case NOTHING -> {}
                case NOT_CONFIGURED ->
                    log.warn("No platform admin yet: set CRM_PLATFORM_ADMIN_EMAIL, _NAME and _PASSWORD and restart");
                case REFUSE_INACTIVE_USER ->
                    throw new IllegalStateException(
                            "The account of CRM_PLATFORM_ADMIN_EMAIL is deactivated; use another email");
                case GRANT_EXISTING_USER -> grant(existingUser.orElseThrow().id());
                case SET_PASSWORD_AND_GRANT -> {
                    AccountSetupService.checkPassword(password);
                    UUID userId = existingUser.orElseThrow().id();
                    userAccountService.setFirstPassword(userId, password);
                    grant(userId);
                }
                case CREATE_USER -> create();
            }
        });
    }

    private void create() {
        if (name.isEmpty()) {
            throw new IllegalStateException("CRM_PLATFORM_ADMIN_NAME is required to make the first platform admin");
        }
        AccountSetupService.checkPassword(password);
        grant(userAccountService.create(email, name, password));
    }

    private void grant(UUID userId) {
        userAccountService.grantPlatformAdmin(userId);
        platformAuditService.recordPlatformAdminCreated(userId);
        log.info("Platform admin made from the start settings");
    }
}
