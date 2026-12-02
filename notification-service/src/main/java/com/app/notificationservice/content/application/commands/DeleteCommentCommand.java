package com.app.notificationservice.content.application.commands;

import java.time.Instant;
import java.util.UUID;

public record DeleteCommentCommand(
        UUID eventId,
        UUID correlationId,
        Instant occurredAt,
        UUID commentId,
        UUID postId,
        UUID authorId
) {
}
