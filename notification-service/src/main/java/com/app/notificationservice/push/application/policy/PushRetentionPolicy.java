package com.app.notificationservice.push.application.policy;

import java.time.Duration;

/**
 * Which finished deliveries the retention job deletes and how much per run; built from
 * {@code notifications.push.retention.*}.
 */
public record PushRetentionPolicy(Duration period, int batchSize, int maxBatchesPerRun) {

    public PushRetentionPolicy {
        if (period == null || !period.isPositive()) {
            throw new IllegalArgumentException("Push retention period must be positive");
        }
        if (batchSize < 1 || maxBatchesPerRun < 1) {
            throw new IllegalArgumentException("Push retention batch size and max batches must be at least 1");
        }
    }
}
