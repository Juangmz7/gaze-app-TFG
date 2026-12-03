package com.app.notificationservice.notification.infrastructure.events;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;

import com.app.notificationservice.shared.infrastructure.events.EventMessage;

/**
 * Mirror of post-command-service's PostCommentLikeDeletedEvent (rk.post.comment.like.deleted); source is the
 * producer's CommentLikeSource name.
 */
@Builder
public record PostCommentLikeDeletedEvent(
        UUID id,
        UUID correlationId,
        Instant occurredAt,
        UUID commentId,
        UUID userId,
        String source,
        int feedPosition
) implements EventMessage {
}
