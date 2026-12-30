package nz.co.fernwork.crm.messaging.mailbox;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * At most 10 tries to connect a mailbox per business in 10 minutes (docs/adr/0018), so the connect form cannot be
 * used to guess passwords of other mailboxes. In memory, so it is per instance and starts again at a restart.
 */
@Component
class ConnectAttemptLimiter {

    static final int TRIES = 10;
    static final Duration WINDOW = Duration.ofMinutes(10);

    private final ConcurrentMap<UUID, Deque<Instant>> tries = new ConcurrentHashMap<>();
    private final Clock clock;

    ConnectAttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    /** TOO_MANY_REQUESTS when the business has tried 10 times in the last 10 minutes. */
    void hit(UUID tenantId) {
        Instant now = clock.instant();
        Deque<Instant> window = tries.computeIfAbsent(tenantId, id -> new ArrayDeque<>());
        synchronized (window) {
            Instant since = now.minus(WINDOW);
            while (!window.isEmpty() && window.peekFirst().isBefore(since)) {
                window.pollFirst();
            }
            if (window.size() >= TRIES) {
                throw new CrmException(ErrorCode.TOO_MANY_REQUESTS);
            }
            window.addLast(now);
        }
    }
}
