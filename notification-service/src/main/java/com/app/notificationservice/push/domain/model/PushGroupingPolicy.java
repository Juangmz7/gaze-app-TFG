package com.app.notificationservice.push.domain.model;

import java.time.Duration;
import java.time.Instant;

/**
 * Debounce with a maximum wait for the pushes of one inbox item. The first activity is pushed at once
 * (leading edge); activity that arrives while a delivery is pending or in flight, or within
 * {@code cooldown} of the last push, is coalesced into one trailing push due at
 * {@code max(lastPushedAt + cooldown, min(now + quietPeriod, firstPendingAt + maxWait))}: every new activity
 * pushes it back by the quiet period, never beyond max-wait after the first pending activity.
 */
public record PushGroupingPolicy(Duration quietPeriod, Duration maxWait, Duration cooldown) {

    public PushGroupingPolicy {
        if (quietPeriod == null || maxWait == null || cooldown == null) {
            throw new IllegalArgumentException("Push grouping durations must not be null");
        }
        if (!quietPeriod.isPositive() || !maxWait.isPositive() || cooldown.isNegative()) {
            throw new IllegalArgumentException(
                    "Push grouping quiet period and max wait must be positive, the cooldown not negative");
        }
        if (quietPeriod.compareTo(maxWait) > 0) {
            throw new IllegalArgumentException("The push grouping quiet period must not exceed the max wait");
        }
    }

    public PushSchedule schedule(PushGroupState state, Instant now) {
        if (state == null || now == null) {
            throw new IllegalArgumentException("Push group state and now must not be null");
        }
        if (!state.coalesced()) {
            return PushSchedule.now(now);
        }
        if (!state.hasUnfinishedDelivery() && cooldownOver(state.lastPushedAt(), now)) {
            return PushSchedule.now(now);
        }

        var firstPendingAt = state.pendingSince() != null ? state.pendingSince() : now;
        var quietUntil = now.plus(quietPeriod);
        var cap = firstPendingAt.plus(maxWait);
        var dueAt = quietUntil.isBefore(cap) ? quietUntil : cap;
        if (state.lastPushedAt() != null) {
            var cooldownUntil = state.lastPushedAt().plus(cooldown);
            dueAt = cooldownUntil.isAfter(dueAt) ? cooldownUntil : dueAt;
        }
        return PushSchedule.trailing(firstPendingAt, dueAt);
    }

    private boolean cooldownOver(Instant lastPushedAt, Instant now) {
        return lastPushedAt == null || !lastPushedAt.plus(cooldown).isAfter(now);
    }
}
