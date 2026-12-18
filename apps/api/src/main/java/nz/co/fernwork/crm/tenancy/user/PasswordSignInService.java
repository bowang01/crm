package nz.co.fernwork.crm.tenancy.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Checks an email and password. Five failed attempts lock the user for 15 minutes. Every failure
 * looks the same to the caller, and an unknown or locked user still costs a password check.
 *
 * <p>No transaction spans the password check: counting the attempt and recording the success are
 * each a short statement, so slow hashing never holds a database connection or row lock.
 */
@Service
public class PasswordSignInService {

    static final int MAX_ATTEMPTS = 5;
    static final Duration LOCKOUT = Duration.ofMinutes(15);

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String unknownUserHash;

    PasswordSignInService(UserAccountRepository userAccountRepository, PasswordEncoder passwordEncoder, Clock clock) {
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.unknownUserHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /** The user id when the email and password are right and the user may sign in. */
    public Optional<UUID> verifyCredentials(String email, String password) {
        Optional<UserAccount> found = userAccountRepository.findByEmail(email.strip());
        if (found.isEmpty()) {
            passwordEncoder.matches(password, unknownUserHash);
            return Optional.empty();
        }
        UserAccount user = found.get();
        UUID userId = user.getId();
        boolean canSignIn = user.canSignIn() && user.getPasswordHash().isPresent();
        String hash = user.getPasswordHash().orElse(unknownUserHash);

        Instant now = clock.instant();
        if (userAccountRepository.claimSignInAttempt(userId, now, now.plus(LOCKOUT), MAX_ATTEMPTS) == 0) {
            passwordEncoder.matches(password, unknownUserHash);
            return Optional.empty();
        }
        if (passwordEncoder.matches(password, hash) && canSignIn) {
            userAccountRepository.recordSuccessfulSignIn(userId, clock.instant());
            return Optional.of(userId);
        }
        return Optional.empty();
    }
}
