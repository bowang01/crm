package nz.co.fernwork.crm.tenancy.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.crypto.Pkce;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Forgotten passwords (docs/adr/0023-teams-deactivation-and-password-reset.md): a one-time link by email, valid for
 * an hour, with which the person chooses a new password. Only the hash of the token is stored. Whether an email
 * belongs to an account is never told to the caller.
 */
@Service
public class PasswordResetService {

    /** A new link for the same account is made at most this often; requests in between send nothing. */
    static final Duration MIN_TIME_BETWEEN_LINKS = Duration.ofMinutes(1);

    private final UserAccountRepository userAccountRepository;
    private final UserTokenRepository userTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    PasswordResetService(
            UserAccountRepository userAccountRepository,
            UserTokenRepository userTokenRepository,
            PasswordEncoder passwordEncoder,
            Clock clock) {
        this.userAccountRepository = userAccountRepository;
        this.userTokenRepository = userTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    /** What the reset email needs; token is the new link's token, emailed and never stored. */
    public record ResetLink(UUID userId, String email, String name, String token) {}

    /**
     * A new reset link for the account with this email (case ignored), which ends its earlier ones. Empty when there
     * is no account that may sign in, or a link was made less than a minute ago: the caller answers the same either
     * way.
     */
    @Transactional
    public Optional<ResetLink> requestReset(String email) {
        // The demo members sign in without a password, and their addresses take no mail (docs/adr/0024)
        if (DemoAccounts.isDemoEmail(email)) {
            return Optional.empty();
        }
        Optional<UserAccount> found =
                userAccountRepository.findAndLockByEmail(email.strip()).filter(UserAccount::canSignIn);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        UserAccount user = found.get();
        Instant now = clock.instant();
        var open = userTokenRepository.findOpen(user.getId(), UserTokenPurpose.RESET_PASSWORD);
        Optional<Instant> newest = open.stream().map(UserToken::getCreatedAt).max(Instant::compareTo);
        if (tooSoon(newest, now)) {
            return Optional.empty();
        }
        open.forEach(old -> old.end(now));
        String token = Pkce.randomToken();
        userTokenRepository.save(UserToken.passwordReset(user.getId(), token, now));
        return Optional.of(new ResetLink(user.getId(), user.getEmail(), user.getDisplayName(), token));
    }

    /**
     * Sets a new password with a reset link and ends it, with every other open link of the account (reset and
     * set-up). RESET_LINK_INVALID when the link is unknown, used, replaced or expired, or the account cannot sign
     * in. Returns the user, whose sessions the caller ends.
     */
    @Transactional
    public UUID reset(String token, String password) {
        AccountSetupService.checkPassword(password);
        Instant now = clock.instant();
        String hash = UserToken.hash(token);
        // Lock order as in requestReset: the account, then its links
        UserAccount user = userTokenRepository
                .findUserIdByHash(hash)
                .flatMap(userAccountRepository::findAndLockById)
                .filter(UserAccount::canSignIn)
                .orElseThrow(() -> new CrmException(ErrorCode.RESET_LINK_INVALID));
        UserToken found = userTokenRepository
                .findAndLockByHash(hash)
                .filter(link -> link.getPurpose() == UserTokenPurpose.RESET_PASSWORD && link.usable(now))
                .orElseThrow(() -> new CrmException(ErrorCode.RESET_LINK_INVALID));
        user.resetPassword(passwordEncoder.encode(password), now);
        found.end(now);
        for (UserTokenPurpose purpose : UserTokenPurpose.values()) {
            userTokenRepository.findOpen(user.getId(), purpose).forEach(open -> open.end(now));
        }
        return user.getId();
    }

    /** Whether the newest open link of the account is younger than a minute, so no new one is made. */
    static boolean tooSoon(Optional<Instant> newestOpenLink, Instant now) {
        return newestOpenLink
                .map(created -> created.plus(MIN_TIME_BETWEEN_LINKS).isAfter(now))
                .orElse(false);
    }
}
