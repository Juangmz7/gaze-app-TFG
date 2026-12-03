package com.app.notificationservice.notification.domain.model;

import java.util.UUID;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;

/**
 * Which notifications an event removes. Every removal deletes the matching rows whether they were
 * read or not, and matching nothing is a success.
 */
public sealed interface NotificationRemoval {

    /** An undone action on a post (unlike, share deleted). */
    record ByActorOnPost(NotificationType type, UUID actorId, UUID postId) implements NotificationRemoval {
        public ByActorOnPost {
            requireAll(type, actorId, postId);
        }
    }

    /** An undone action on a comment (comment like deleted). */
    record ByActorOnComment(NotificationType type, UUID actorId, UUID commentId) implements NotificationRemoval {
        public ByActorOnComment {
            requireAll(type, actorId, commentId);
        }
    }

    /** A join request that is no longer actionable (cancelled, accepted or declined). */
    record ByActorOnCollab(NotificationType type, UUID actorId, UUID collabId) implements NotificationRemoval {
        public ByActorOnCollab {
            requireAll(type, actorId, collabId);
        }
    }

    /** An undone action on a user (unfollow). */
    record ByActorToRecipient(NotificationType type, UUID actorId, UUID recipientId) implements NotificationRemoval {
        public ByActorToRecipient {
            requireAll(type, actorId, recipientId);
        }
    }

    /** A deleted post: every notification about it. */
    record ByPost(UUID postId) implements NotificationRemoval {
        public ByPost {
            requireAll(postId);
        }
    }

    /** A deleted comment: every notification about it and every reply notification of a reply to it. */
    record ByComment(UUID commentId) implements NotificationRemoval {
        public ByComment {
            requireAll(commentId);
        }
    }

    /** A deleted collab: every notification about it. */
    record ByCollab(UUID collabId) implements NotificationRemoval {
        public ByCollab {
            requireAll(collabId);
        }
    }

    /** A deleted user: every notification the user received or caused. */
    record ByUser(UUID userId) implements NotificationRemoval {
        public ByUser {
            requireAll(userId);
        }
    }

    /** A new block: every notification between both users, in both directions. */
    record BetweenUsers(UUID userId, UUID otherUserId) implements NotificationRemoval {
        public BetweenUsers {
            requireAll(userId, otherUserId);
        }
    }

    static NotificationRemoval postLike(UUID actorId, UUID postId) {
        return new ByActorOnPost(NotificationType.POST_LIKE, actorId, postId);
    }

    static NotificationRemoval postShare(UUID actorId, UUID postId) {
        return new ByActorOnPost(NotificationType.POST_SHARE, actorId, postId);
    }

    static NotificationRemoval commentLike(UUID actorId, UUID commentId) {
        return new ByActorOnComment(NotificationType.COMMENT_LIKE, actorId, commentId);
    }

    static NotificationRemoval collabRequest(UUID requesterId, UUID collabId) {
        return new ByActorOnCollab(NotificationType.COLLAB_REQUEST, requesterId, collabId);
    }

    static NotificationRemoval follow(UUID followerId, UUID followedId) {
        return new ByActorToRecipient(NotificationType.FOLLOW, followerId, followedId);
    }

    static NotificationRemoval post(UUID postId) {
        return new ByPost(postId);
    }

    static NotificationRemoval comment(UUID commentId) {
        return new ByComment(commentId);
    }

    static NotificationRemoval collab(UUID collabId) {
        return new ByCollab(collabId);
    }

    static NotificationRemoval user(UUID userId) {
        return new ByUser(userId);
    }

    static NotificationRemoval betweenUsers(UUID userId, UUID otherUserId) {
        return new BetweenUsers(userId, otherUserId);
    }

    private static void requireAll(Object... values) {
        for (var value : values) {
            if (value == null) {
                throw new InvalidNotificationException("Notification removal criteria must not be null");
            }
        }
    }
}
