package com.app.notificationservice.notification.domain.model.valueobj;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;

/**
 * Which inbox item a notification is aggregated into: notifications of the same recipient, the same
 * type and the same key form one group ("alice and 3 others liked your post"). Follows are grouped
 * per UTC day of the event, and collab requests and their answers are never grouped (each request
 * keeps its own Accept / Decline in the app), so their key is the notification itself.
 */
public record GroupKey(String value) {

    public static final int MAX_LENGTH = 100;

    private static final String POST_PREFIX = "post:";
    private static final String COMMENT_PREFIX = "comment:";
    private static final String DAY_PREFIX = "day:";
    private static final String NOTIFICATION_PREFIX = "notification:";

    public GroupKey {
        if (value == null || value.isBlank()) {
            throw new InvalidNotificationException("Group key must not be blank");
        }
        if (value.length() > MAX_LENGTH) {
            throw new InvalidNotificationException(String.format(
                    "Group key must be at most %d characters", MAX_LENGTH));
        }
    }

    public static GroupKey of(
            NotificationType type, NotificationId notificationId, NotificationTarget target, Instant occurredAt) {
        require(type, "type");
        require(target, "target");

        return switch (type) {
            case POST_LIKE, POST_COMMENT, POST_SHARE -> keyed(POST_PREFIX, target.postId(), "postId");
            case COMMENT_REPLY -> keyed(COMMENT_PREFIX, target.repliedCommentId(), "repliedCommentId");
            case COMMENT_LIKE -> keyed(COMMENT_PREFIX, target.commentId(), "commentId");
            case FOLLOW -> new GroupKey(String.format("%s%s", DAY_PREFIX,
                    LocalDate.ofInstant(require(occurredAt, "occurredAt"), ZoneOffset.UTC)));
            case COLLAB_REQUEST, COLLAB_REQUEST_ACCEPTED, COLLAB_REQUEST_DECLINED ->
                    keyed(NOTIFICATION_PREFIX, require(notificationId, "notification id").value(), "notification id");
        };
    }

    private static GroupKey keyed(String prefix, UUID id, String name) {
        return new GroupKey(String.format("%s%s", prefix, require(id, name)));
    }

    private static <T> T require(T value, String name) {
        if (value == null) {
            throw new InvalidNotificationException(String.format("Group key %s must not be null", name));
        }
        return value;
    }
}
