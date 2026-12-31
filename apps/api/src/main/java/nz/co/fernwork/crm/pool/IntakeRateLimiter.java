package nz.co.fernwork.crm.pool;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * Fixed one-minute windows in memory (docs/adr/0006-pool-intake.md): a limit per source, a stricter one per
 * address and source, and one per address for keys that do not exist. One API instance and no new dependency;
 * the counts start again when it restarts. The address is never a limit of its own for valid keys, because
 * until the proxy forwards the real address every request seems to come from the proxy: it would be one shared
 * limit for all tenants. The source limit is the one that always counts.
 */
@Component
class IntakeRateLimiter {

    static final int PER_SOURCE_PER_MINUTE = 60;
    static final int PER_SOURCE_AND_ADDRESS_PER_MINUTE = 30;
    static final int UNKNOWN_KEYS_PER_ADDRESS_PER_MINUTE = 20;
    private static final int MAX_BUCKETS = 10_000;

    private record Window(long minute, int count) {}

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    IntakeRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Counts a request with a key that does not exist; TOO_MANY_REQUESTS over the limit. */
    void hitUnknownKey(String address) {
        hit("unknown-key:" + address, UNKNOWN_KEYS_PER_ADDRESS_PER_MINUTE);
    }

    /** Counts one request of this address to this source; TOO_MANY_REQUESTS over the limit. */
    void hitSourceAndAddress(UUID sourceId, String address) {
        hit("source-address:" + sourceId + ":" + address, PER_SOURCE_AND_ADDRESS_PER_MINUTE);
    }

    /** Counts one request of this source; TOO_MANY_REQUESTS over the limit. */
    void hitSource(UUID sourceId) {
        hit("source:" + sourceId, PER_SOURCE_PER_MINUTE);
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
            throw new CrmException(ErrorCode.TOO_MANY_REQUESTS, "Too many enquiries");
        }
    }
}
