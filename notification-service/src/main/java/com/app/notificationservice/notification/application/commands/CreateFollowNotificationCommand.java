package com.app.notificationservice.notification.application.commands;

import java.time.Instant;
import java.util.UUID;

public record CreateFollowNotificationCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID followerId,
        UUID followedId
) {
}
