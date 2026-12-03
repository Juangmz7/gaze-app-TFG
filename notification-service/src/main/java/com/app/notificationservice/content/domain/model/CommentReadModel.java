package com.app.notificationservice.content.domain.model;

import java.util.UUID;

/** What the notification rules need to know about a comment. */
public record CommentReadModel(UUID commentId, UUID postId, UUID authorId, UUID replyTo, boolean deleted) {
}
