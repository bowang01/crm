package nz.co.fernwork.crm.shared.web;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Fixed one-minute windows in memory for the public pages that a link opens (quote answer, review;
 * docs/adr/0010-delivery-wrap-up.md): a limit per link and one per address for links that do not exist. One API
 * instance and no new dependency; the counts start again when it restarts. There is no limit per address for valid
 * links, because until the proxy forwards the real address every request seems to come from the proxy.
 */
@Component
public class PublicPageRateLimiter {

    static final int PER_LINK_PER_MINUTE = 30;
    static final int UNKNOWN_LINKS_PER_ADDRESS_PER_MINUTE = 20;
    static final int PASSWORD_RESETS_PER_ADDRESS_PER_MINUTE = 5;
    static final int DEMO_SIGN_INS_PER_ADDRESS_PER_MINUTE = 10;
    private static final int MAX_BUCKETS = 10_000;

    private record Window(long minute, int count) {}

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    PublicPageRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Counts one request with a link that does not exist; TOO_MANY_REQUESTS over the limit. */
    public void hitUnknownLink(String address) {
        hit("unknown:" + address, UNKNOWN_LINKS_PER_ADDRESS_PER_MINUTE);
    }

    /** Counts one request with an existing link; TOO_MANY_REQUESTS over the limit. */
    public void hitLink(String token) {
        hit("link:" + token, PER_LINK_PER_MINUTE);
    }

    /**
     * Counts one request for a password reset link from this address (docs/adr/0023); TOO_MANY_REQUESTS over the
     * limit. Each account also gets at most one link a minute, whoever asks (PasswordResetService).
     */
    public void hitPasswordReset(String address) {
        hit("reset:" + address, PASSWORD_RESETS_PER_ADDRESS_PER_MINUTE);
    }

    /** Counts one entry into the demo business from this address (docs/adr/0024); TOO_MANY_REQUESTS over the limit. */
    public void hitDemoSignIn(String address) {
        hit("demo:" + address, DEMO_SIGN_INS_PER_ADDRESS_PER_MINUTE);
    }

    private void hit(String bucket, int limit) {
        long minute = clock.millis() / 60_000;
        Window window = windows.merge(
                bucket,
                new Window(minute, 1),
                (old, fresh) -> old.minute() == minute ? new Window(minute, old.count() + 1) : fresh);
        if (windows.size() > MAX_BUCKETS) {
            windows.values().removeIf(old -> old.minute() < minute);
        }
        if (window.count() > limit) {
            throw new CrmException(ErrorCode.TOO_MANY_REQUESTS, "Too many requests");
        }
    }
}
