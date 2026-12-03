package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of post-command-service's CommentCreatedEvent (rk.post.comment.created). */
@Builder
public record CommentCreatedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID commentId,
        UUID postId,
        UUID userId,
        String content,
        UUID replyTo,
        Instant createdAt,
        Instant updatedAt
) implements EventMessage {
}
