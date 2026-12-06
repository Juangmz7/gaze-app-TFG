package com.app.notificationservice.shared.testutil;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * The service clock in tests: it follows the system clock until a test fixes it with {@link #set}, then only
 * moves when the test calls {@link #advance}; {@link #reset} goes back to the system clock. Lets the push
 * scheduling be tested without sleeping.
 */
public final class ControllableClock extends Clock {

    private volatile Instant fixed;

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
        var current = fixed;
        return current != null ? current : Instant.now();
    }

    public void set(Instant instant) {
        fixed = Objects.requireNonNull(instant);
    }

    public Instant advance(Duration duration) {
        var current = fixed;
        if (current == null) {
            throw new IllegalStateException("set the clock before advancing it");
        }
        fixed = current.plus(Objects.requireNonNull(duration));
        return fixed;
    }

    public void reset() {
        fixed = null;
    }
}
