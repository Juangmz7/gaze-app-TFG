package com.app.notificationservice.content.application.commands;

import java.time.Instant;
import java.util.UUID;

/** {@code version} orders the comment's events: its updatedAt (CommentUpdatedEvent has no occurredAt). */
public record SyncCommentCommand(
        UUID eventId,
        UUID correlationId,
        Instant version,
        UUID commentId,
        UUID postId,
        UUID authorId,
        String content,
        UUID replyTo
) {
}
