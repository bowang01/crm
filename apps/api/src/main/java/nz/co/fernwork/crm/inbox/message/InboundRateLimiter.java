package nz.co.fernwork.crm.inbox.message;

import java.time.Clock;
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
 * At most 120 messages a minute for one business (docs/adr/0007-email-sms-and-inbox.md). In memory, so it is per
 * instance and starts again at a restart, like the limits of the pool intake.
 */
@Component
class InboundRateLimiter {

    static final int PER_MINUTE = 120;

    private final ConcurrentMap<UUID, Deque<Instant>> hits = new ConcurrentHashMap<>();
    private final Clock clock;

    InboundRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** TOO_MANY_REQUESTS when the business has had 120 messages in the last minute. */
    void hit(UUID tenantId) {
        Instant now = clock.instant();
        Deque<Instant> window = hits.computeIfAbsent(tenantId, id -> new ArrayDeque<>());
        synchronized (window) {
            Instant since = now.minusSeconds(60);
            while (!window.isEmpty() && window.peekFirst().isBefore(since)) {
                window.pollFirst();
            }
            if (window.size() >= PER_MINUTE) {
                throw new CrmException(ErrorCode.TOO_MANY_REQUESTS);
            }
            window.addLast(now);
        }
    }
}
