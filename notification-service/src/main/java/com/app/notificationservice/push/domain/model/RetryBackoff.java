package com.app.notificationservice.push.domain.model;

import java.time.Duration;

/** Exponential back-off: {@code initial}, doubled after every failed attempt, never above {@code max}. */
public record RetryBackoff(Duration initial, Duration max) {

    private static final int MAX_DOUBLINGS = 30;

    public RetryBackoff {
        if (initial == null || max == null) {
            throw new IllegalArgumentException("Back-off durations must not be null");
        }
        if (initial.isNegative() || initial.isZero()) {
            throw new IllegalArgumentException("The initial back-off must be positive");
        }
        if (max.compareTo(initial) < 0) {
            throw new IllegalArgumentException("The max back-off must not be shorter than the initial one");
        }
    }

    /** Delay before the next attempt, after {@code attempts} failed ones (1 = the first failure). */
    public Duration delayAfter(int attempts) {
        if (attempts < 1) {
            throw new IllegalArgumentException("attempts must be at least 1");
        }
        var doublings = Math.min(attempts - 1, MAX_DOUBLINGS);
        var delay = initial.multipliedBy(1L << doublings);
        return delay.compareTo(max) > 0 ? max : delay;
    }
}
