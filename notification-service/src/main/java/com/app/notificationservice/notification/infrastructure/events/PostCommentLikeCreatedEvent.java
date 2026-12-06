package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/**
 * Mirror of post-command-service's PostCommentLikeCreatedEvent (rk.post.comment.like.created); source is the
 * producer's CommentLikeSource name.
 */
@Builder
public record PostCommentLikeCreatedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID postId,
        UUID commentId,
        UUID userId,
        String source,
        int feedPosition,
        Instant createdAt
) implements EventMessage {
}
