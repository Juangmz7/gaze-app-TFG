package com.app.notificationservice.push.domain.model;

import java.time.Instant;

/**
 * When the pending delivery of an inbox item becomes due. {@code firstPendingAt} is the start of the
 * pending burst (the max-wait cap counts from it); {@code leadingEdge} = sent at once.
 */
public record PushSchedule(Instant firstPendingAt, Instant dueAt, boolean leadingEdge) {

    public PushSchedule {
        if (firstPendingAt == null || dueAt == null) {
            throw new IllegalArgumentException("Push schedule instants must not be null");
        }
    }

    public static PushSchedule now(Instant now) {
        return new PushSchedule(now, now, true);
    }

    public static PushSchedule trailing(Instant firstPendingAt, Instant dueAt) {
        return new PushSchedule(firstPendingAt, dueAt, false);
    }
}
