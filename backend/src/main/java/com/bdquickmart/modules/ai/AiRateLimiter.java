package com.bdquickmart.modules.ai;

import com.bdquickmart.config.AppProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Per-user sliding-window rate limiter for the chatbot (default 20 requests
 * per minute, configurable via {@code AI_RATE_LIMIT_PER_MINUTE}).
 *
 * <p>State is held in memory on this single application instance. That is
 * sufficient for the current single-instance Render deployment; if the backend
 * is ever scaled horizontally, replace this with a shared store (for example
 * Redis) so the limit is enforced across instances. The map is bounded: stale
 * buckets are pruned when it grows beyond {@value #MAX_TRACKED_USERS}.
 */
@Component
public class AiRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int MAX_TRACKED_USERS = 10_000;

    private final AppProperties appProperties;
    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> buckets = new ConcurrentHashMap<>();

    public AiRateLimiter(AppProperties appProperties, Clock clock) {
        this.appProperties = appProperties;
        this.clock = clock;
    }

    /** Records one request for the user if they are under the per-minute limit. */
    public boolean tryAcquire(String userPublicId) {
        int limit = appProperties.ai() == null
                ? 20 : appProperties.ai().resolvedRateLimitPerMinute();
        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW);
        Deque<Instant> bucket = buckets.computeIfAbsent(userPublicId, key -> new ArrayDeque<>());
        boolean allowed;
        synchronized (bucket) {
            while (!bucket.isEmpty() && !bucket.peekFirst().isAfter(cutoff)) {
                bucket.pollFirst();
            }
            allowed = bucket.size() < limit;
            if (allowed) {
                bucket.addLast(now);
            }
        }
        if (buckets.size() > MAX_TRACKED_USERS) {
            buckets.entrySet().removeIf(entry -> {
                Deque<Instant> value = entry.getValue();
                synchronized (value) {
                    return value.isEmpty() || !value.peekLast().isAfter(cutoff);
                }
            });
        }
        return allowed;
    }

    /** Clears all buckets (test helper). */
    public void reset() {
        buckets.clear();
    }
}
