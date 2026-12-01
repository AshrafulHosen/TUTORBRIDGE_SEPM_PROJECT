package com.tutorbridge.auth;

import com.tutorbridge.common.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;

/**
 * Sliding-window per-email login rate limiter enforcing at most 5 failed attempts per minute.
 */
@Component
public class LoginRateLimiter {

    static final int MAX_ATTEMPTS = 5;
    static final Duration WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final ConcurrentMap<String, Deque<Instant>> attemptsByEmail = new ConcurrentHashMap<>();

    public LoginRateLimiter(Clock clock) {
        this.clock = clock;
    }

    public void checkAllowed(String email) {
        String key = normalize(email);
        Deque<Instant> timestamps = attemptsByEmail.get(key);
        if (timestamps == null) {
            return;
        }
        Instant now = clock.instant();
        synchronized (timestamps) {
            pruneExpired(timestamps, now);
            if (timestamps.size() >= MAX_ATTEMPTS) {
                Instant oldest = timestamps.peekFirst();
                long retryAfter = oldest == null
                        ? WINDOW.toSeconds()
                        : Math.max(1L, Duration.between(now, oldest.plus(WINDOW)).getSeconds());
                throw new TooManyRequestsException(
                        "Too many login attempts. Please wait a minute and try again.",
                        retryAfter);
            }
        }
    }

    public void recordFailure(String email) {
        String key = normalize(email);
        Instant now = clock.instant();
        Deque<Instant> timestamps = attemptsByEmail.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            pruneExpired(timestamps, now);
            timestamps.addLast(now);
        }
    }

    public void clear(String email) {
        attemptsByEmail.remove(normalize(email));
    }

    private static void pruneExpired(Deque<Instant> timestamps, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.removeFirst();
        }
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
