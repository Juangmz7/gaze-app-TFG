package com.app.notificationservice.notification.application.commands;

import java.time.Instant;
import java.util.UUID;

public record CreateCommentLikeNotificationCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID commentId,
        UUID likerId
) {
}
