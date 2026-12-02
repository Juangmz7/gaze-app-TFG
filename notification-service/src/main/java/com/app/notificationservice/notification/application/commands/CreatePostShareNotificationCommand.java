package com.app.notificationservice.notification.application.commands;

import java.time.Instant;
import java.util.UUID;

public record CreatePostShareNotificationCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID postId,
        UUID sharerId
) {
}
