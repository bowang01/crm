package nz.co.fernwork.crm.tenancy.user;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sign-in accounts. Sprint 1 adds invitations, email confirmation and password reset. */
@Service
public class UserAccountService {

    /** The parts of a user the session needs. */
    public record UserSummary(UUID id, String displayName, String email) {}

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

    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        return userAccountRepository.findByEmail(email).isPresent();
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
                .map(user -> new UserSummary(user.getId(), user.getDisplayName(), user.getEmail()));
    }
}
