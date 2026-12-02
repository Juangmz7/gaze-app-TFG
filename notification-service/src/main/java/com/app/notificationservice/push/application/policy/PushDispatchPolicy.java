package com.app.notificationservice.push.application.policy;

import java.time.Duration;

import com.app.notificationservice.push.domain.model.RetryBackoff;

/** How the dispatchers claim, retry and send; built from {@code notifications.push.*}. */
public record PushDispatchPolicy(
        int batchSize,
        int maxAttempts,
        Duration lockTimeout,
        RetryBackoff backoff,
        Duration timeToLive
) {

    public PushDispatchPolicy {
        if (batchSize < 1 || maxAttempts < 1) {
            throw new IllegalArgumentException("Push batch size and max attempts must be at least 1");
        }
        if (lockTimeout == null || !lockTimeout.isPositive() || timeToLive == null || !timeToLive.isPositive()) {
            throw new IllegalArgumentException("Push lock timeout and time-to-live must be positive");
        }
        if (backoff == null) {
            throw new IllegalArgumentException("Push back-off must not be null");
        }
    }
}
