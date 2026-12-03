package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

/**
 * Mirror of post-command-service's CommentUpdatedEvent (rk.post.comment.updated). It has no envelope: the event id
 * and correlation id are the AMQP message id and correlation id the producer's outbox relay sets.
 */
@Builder
public record CommentUpdatedEvent(
        UUID commentId,
        UUID postId,
        UUID userId,
        String content,
        UUID replyTo,
        Instant createdAt,
        Instant updatedAt
) {
}
