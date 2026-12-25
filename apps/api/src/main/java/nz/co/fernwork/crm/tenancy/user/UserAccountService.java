package nz.co.fernwork.crm.tenancy.user;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sign-in accounts. Set-up links are in AccountSetupService; invitations and password reset come later. */
@Service
public class UserAccountService {

    /** The parts of a user the session needs. */
    public record UserSummary(UUID id, String displayName, String email, boolean platformAdmin) {}

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    UserAccountService(UserAccountRepository userAccountRepository, PasswordEncoder passwordEncoder, Clock clock) {
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Transactional
    public UUID create(String email, String displayName, String rawPassword) {
        return userAccountRepository
                .save(new UserAccount(email, displayName, passwordEncoder.encode(rawPassword), clock.instant()))
                .getId();
    }

    /** A user who chooses a password later, through a set-up link (docs/adr/0017). Joins the caller's transaction. */
    @Transactional
    public UUID createWithoutPassword(String email, String displayName) {
        return userAccountRepository
                .save(new UserAccount(email, displayName, null, clock.instant()))
                .getId();
    }

    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        return userAccountRepository.findByEmail(email).isPresent();
    }

    /** The user with this email, case ignored; deleted users are not found. */
    @Transactional(readOnly = true)
    public Optional<UUID> findIdByEmail(String email) {
        return userAccountRepository.findByEmail(email.strip()).map(UserAccount::getId);
    }

    /** Whether the user has chosen a password; false for an unknown user. */
    @Transactional(readOnly = true)
    public boolean hasPassword(UUID userId) {
        return userAccountRepository
                .findById(userId)
                .filter(UserAccount::hasPassword)
                .isPresent();
    }

    /** Active and a platform admin; checked on every request to the platform area (docs/adr/0017). */
    @Transactional(readOnly = true)
    public boolean isPlatformAdmin(UUID userId) {
        return userAccountRepository.isPlatformAdmin(userId);
    }

    /** Whether any user, deleted ones included, has this email, case ignored; such an email cannot be used again. */
    @Transactional(readOnly = true)
    public boolean emailTaken(String email) {
        return userAccountRepository.existsAnyByEmail(email.strip());
    }

    /** The first password of a user who has none; the caller checks the password rules. */
    @Transactional
    public void setFirstPassword(UUID userId, String rawPassword) {
        userAccountRepository
                .findById(userId)
                .orElseThrow(() -> new IllegalStateException("No such user"))
                .setFirstPassword(passwordEncoder.encode(rawPassword), clock.instant());
    }

    /** A platform admin who can sign in exists. */
    @Transactional(readOnly = true)
    public boolean existsPlatformAdmin() {
        return userAccountRepository.existsPlatformAdmin();
    }

    /** Makes an existing user a platform admin; their password stays. */
    @Transactional
    public void grantPlatformAdmin(UUID userId) {
        userAccountRepository
                .findById(userId)
                .orElseThrow(() -> new IllegalStateException("No such user"))
                .grantPlatformAdmin(clock.instant());
    }

    /** Active and not deleted; checked on every request. */
    @Transactional(readOnly = true)
    public boolean isActive(UUID userId) {
        return userAccountRepository.isActive(userId);
    }

    @Transactional(readOnly = true)
    public Optional<UserSummary> findSummary(UUID userId) {
        return userAccountRepository
                .findById(userId)
                .filter(UserAccount::canSignIn)
                .map(user ->
                        new UserSummary(user.getId(), user.getDisplayName(), user.getEmail(), user.isPlatformAdmin()));
    }
}
