package com.app.notificationservice.shared.testutil;

import java.time.Instant;
import java.util.UUID;

import com.app.notificationservice.notification.domain.enums.NotificationType;

/** A notifications row as integration tests read it back. */
public record StoredNotification(
        UUID id,
        UUID recipientId,
        UUID actorId,
        NotificationType type,
        UUID postId,
        UUID commentId,
        UUID collabId,
        UUID sourceEventId,
        Instant createdAt,
        Instant readAt
) {
}
