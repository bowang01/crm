package nz.co.fernwork.crm.shared.web;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PublicPageRateLimiterTests {

    @Test
    void aLinkIsLimitedPerMinuteAndStartsAgainNextMinute() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-22T01:00:10Z"));
        PublicPageRateLimiter limiter = new PublicPageRateLimiter(clock);
        for (int i = 0; i < PublicPageRateLimiter.PER_LINK_PER_MINUTE; i++) {
            limiter.hitLink("token-a");
        }

        CrmException e = assertThrows(CrmException.class, () -> limiter.hitLink("token-a"));
        assertDoesNotThrow(() -> limiter.hitLink("token-b"));
        clock.set(Instant.parse("2026-12-22T01:01:00Z"));
        assertDoesNotThrow(() -> limiter.hitLink("token-a"));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, e.code());
    }

    @Test
    void anAddressGuessingLinksIsStopped() {
        PublicPageRateLimiter limiter =
                new PublicPageRateLimiter(new MutableClock(Instant.parse("2026-12-22T01:00:10Z")));
        for (int i = 0; i < PublicPageRateLimiter.UNKNOWN_LINKS_PER_ADDRESS_PER_MINUTE; i++) {
            limiter.hitUnknownLink("203.0.113.5");
        }

        assertThrows(CrmException.class, () -> limiter.hitUnknownLink("203.0.113.5"));
        assertDoesNotThrow(() -> limiter.hitUnknownLink("203.0.113.6"));
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void set(Instant value) {
            now = value;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
