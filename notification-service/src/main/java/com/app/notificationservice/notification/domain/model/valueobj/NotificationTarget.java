package com.app.notificationservice.notification.domain.model.valueobj;

import java.util.UUID;

/**
 * What a notification is about. Which ids are set depends on the type (see the factories of
 * {@code Notification}); the rest are null. {@code repliedCommentId} is the comment a COMMENT_REPLY
 * answers: it is not stored on the notification, it only decides the reply's group ({@link GroupKey}).
 */
public record NotificationTarget(UUID postId, UUID commentId, UUID collabId, UUID repliedCommentId) {

    public static NotificationTarget none() {
        return new NotificationTarget(null, null, null, null);
    }

    public static NotificationTarget post(UUID postId) {
        return new NotificationTarget(postId, null, null, null);
    }

    public static NotificationTarget comment(UUID postId, UUID commentId) {
        return new NotificationTarget(postId, commentId, null, null);
    }

    public static NotificationTarget reply(UUID postId, UUID replyCommentId, UUID repliedCommentId) {
        return new NotificationTarget(postId, replyCommentId, null, repliedCommentId);
    }

    public static NotificationTarget collab(UUID collabId) {
        return new NotificationTarget(null, null, collabId, null);
    }
}
