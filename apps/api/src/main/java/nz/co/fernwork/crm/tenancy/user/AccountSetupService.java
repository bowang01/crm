package nz.co.fernwork.crm.tenancy.user;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.shared.crypto.Pkce;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The set-up link of a new admin (docs/adr/0017) or an invited member (docs/adr/0022): a one-time token with which they choose their first password.
 * Only the hash of the token is stored; the token itself is shown once to whoever made the link.
 */
@Service
public class AccountSetupService {

    /** The shortest password a set-up link accepts. */
    static final int MIN_PASSWORD_LENGTH = 12;

    /** bcrypt reads at most 72 bytes; a longer password would be cut off without notice. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final UserAccountRepository userAccountRepository;
    private final UserTokenRepository userTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    AccountSetupService(
            UserAccountRepository userAccountRepository,
            UserTokenRepository userTokenRepository,
            PasswordEncoder passwordEncoder,
            Clock clock) {
        this.userAccountRepository = userAccountRepository;
        this.userTokenRepository = userTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    /**
     * A new set-up link for a user who has no password yet; earlier links of the user stop working. Returns the
     * token, which is not stored. CONFLICT when the user already chose a password.
     */
    @Transactional
    public String newSetupLink(UUID userId) {
        UserAccount user = userAccountRepository
                .findById(userId)
                .filter(UserAccount::canSignIn)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (user.hasPassword()) {
            throw new CrmException(ErrorCode.CONFLICT, "The user has already chosen a password");
        }
        Instant now = clock.instant();
        userTokenRepository.findOpen(userId, UserTokenPurpose.ACCOUNT_SETUP).forEach(old -> old.end(now));
        String token = Pkce.randomToken();
        userTokenRepository.save(UserToken.accountSetup(userId, token, now));
        return token;
    }

    /** Ends the user's open set-up links, when the invitation they were made for is cancelled (docs/adr/0022). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void endSetupLinks(UUID userId) {
        Instant now = clock.instant();
        userTokenRepository.findOpen(userId, UserTokenPurpose.ACCOUNT_SETUP).forEach(open -> open.end(now));
    }

    /**
     * Sets the first password with a set-up link and ends the link. SETUP_LINK_INVALID when the link is unknown,
     * used, replaced or expired, or the user cannot sign in or already has a password. Returns the user.
     */
    @Transactional
    public UUID setUp(String token, String password) {
        checkPassword(password);
        Instant now = clock.instant();
        UserToken found = userTokenRepository
                .findAndLockByHash(UserToken.hash(token))
                .filter(link -> link.getPurpose() == UserTokenPurpose.ACCOUNT_SETUP && link.usable(now))
                .orElseThrow(() -> new CrmException(ErrorCode.SETUP_LINK_INVALID));
        UserAccount user = userAccountRepository
                .findById(found.getUserId())
                .filter(account -> account.canSignIn() && !account.hasPassword())
                .orElseThrow(() -> new CrmException(ErrorCode.SETUP_LINK_INVALID));
        user.setFirstPassword(passwordEncoder.encode(password), now);
        found.end(now);
        return user.getId();
    }

    /** At least 12 characters and at most 72 bytes (bcrypt); VALIDATION_FAILED otherwise. */
    public static void checkPassword(String password) {
        if (password.length() < MIN_PASSWORD_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES
                || password.isBlank()) {
            throw new CrmException(
                    ErrorCode.VALIDATION_FAILED, "The password needs 12 characters or more and at most 72 bytes");
        }
    }
}
