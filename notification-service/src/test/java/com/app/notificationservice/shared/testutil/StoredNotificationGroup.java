package com.app.notificationservice.shared.testutil;

import java.time.Instant;
import java.util.UUID;

import com.app.notificationservice.notification.domain.enums.NotificationCategory;
import com.app.notificationservice.notification.domain.enums.NotificationType;

/** A notification_groups row (an inbox item) as integration tests read it back. */
public record StoredNotificationGroup(
        UUID id,
        UUID recipientId,
        NotificationType type,
        NotificationCategory category,
        String groupKey,
        UUID postId,
        UUID commentId,
        UUID collabId,
        UUID latestNotificationId,
        UUID latestActorId,
        int actorCount,
        Instant lastActivityAt,
        Instant readAt,
        Instant createdAt,
        Instant lastPushedAt
) {

    public boolean unread() {
        return readAt == null;
    }
}
