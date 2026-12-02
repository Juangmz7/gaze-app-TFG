package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/** Mirror of post-command-service's CommentDeletedEvent (rk.post.comment.deleted). */
@Builder
public record CommentDeletedEvent(
        UUID id,
        UUID correlationId,
        UUID commentId,
        UUID postId,
        UUID userId,
        Instant occurredAt
) implements EventMessage {
}
