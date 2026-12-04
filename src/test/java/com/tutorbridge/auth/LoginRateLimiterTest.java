package com.tutorbridge.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tutorbridge.common.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LoginRateLimiterTest {

    @Test
    void blocksSixthAttemptWithinOneMinuteAndUnblocksAfterWindowExpires() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-30T10:00:00Z"));
        LoginRateLimiter limiter = new LoginRateLimiter(clock);
        String email = "Guardian@Example.com";

        for (int i = 0; i < 5; i++) {
            limiter.checkAllowed(email);
            limiter.recordFailure("guardian@example.com");
            clock.advance(Duration.ofSeconds(5));
        }

        assertThatThrownBy(() -> limiter.checkAllowed(email))
                .isInstanceOf(TooManyRequestsException.class)
                .satisfies(ex -> assertThat(((TooManyRequestsException) ex).getRetryAfterSeconds()).isPositive());

        clock.advance(Duration.ofSeconds(36));

        assertThatCode(() -> limiter.checkAllowed(email)).doesNotThrowAnyException();
    }

    @Test
    void clearResetsFailureCounter() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-30T10:00:00Z"));
        LoginRateLimiter limiter = new LoginRateLimiter(clock);
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("user@example.com");
        }

        limiter.clear("user@example.com");

        assertThatCode(() -> limiter.checkAllowed("user@example.com")).doesNotThrowAnyException();
    }

    private static final class MutableClock extends Clock {

        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration duration) {
            this.current = this.current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
