package com.app.notificationservice.notification.domain.model.valueobj;

import java.util.UUID;

/**
 * What a notification is about. Which ids are set depends on the type (see the factories of
 * {@code Notification}); the rest are null.
 */
public record NotificationTarget(UUID postId, UUID commentId, UUID collabId) {

    public static NotificationTarget none() {
        return new NotificationTarget(null, null, null);
    }

    public static NotificationTarget post(UUID postId) {
        return new NotificationTarget(postId, null, null);
    }

    public static NotificationTarget comment(UUID postId, UUID commentId) {
        return new NotificationTarget(postId, commentId, null);
    }

    public static NotificationTarget collab(UUID collabId) {
        return new NotificationTarget(null, null, collabId);
    }
}
