package com.app.notificationservice.notification.domain.enums;

public enum NotificationType {
    FOLLOW(NotificationCategory.OTHER),
    POST_LIKE(NotificationCategory.LIKES),
    POST_COMMENT(NotificationCategory.COMMENTS),
    COMMENT_REPLY(NotificationCategory.COMMENTS),
    COMMENT_LIKE(NotificationCategory.LIKES),
    POST_SHARE(NotificationCategory.OTHER),
    COLLAB_REQUEST(NotificationCategory.COLLABORATIONS),
    COLLAB_REQUEST_ACCEPTED(NotificationCategory.COLLABORATIONS),
    COLLAB_REQUEST_DECLINED(NotificationCategory.COLLABORATIONS);

    private final NotificationCategory category;

    NotificationType(NotificationCategory category) {
        this.category = category;
    }

    public NotificationCategory category() {
        return category;
    }
}
