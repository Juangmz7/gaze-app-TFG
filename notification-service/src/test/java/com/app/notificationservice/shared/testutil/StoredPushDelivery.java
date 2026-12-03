package com.app.notificationservice.shared.testutil;

import java.time.Instant;
import java.util.UUID;

import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;

/** A push_deliveries row as integration tests read it back. */
public record StoredPushDelivery(
        UUID id,
        UUID groupId,
        UUID deviceId,
        PushDeliveryStatus status,
        int attempts,
        String lastError,
        Instant lockedAt,
        Instant nextAttemptAt,
        Instant firstPendingAt,
        Instant createdAt,
        Instant sentAt
) {
}
