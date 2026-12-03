package com.app.notificationservice.notification.application.commands;

import java.time.Instant;
import java.util.UUID;

public record CreateCommentNotificationsCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID commentId,
        UUID postId,
        UUID authorId,
        UUID replyTo
) {
}
