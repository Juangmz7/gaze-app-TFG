package com.app.notificationservice.notification.domain.enums;

import java.util.Locale;
import java.util.Optional;

import com.app.notificationservice.notification.domain.exception.InvalidNotificationFilterException;

/**
 * The inbox filter of the app (its NotificationFilter, lowercase on the wire). Every filter but
 * {@link #ALL} lists one category; {@link NotificationCategory#OTHER} items (follows, reposts) are only
 * listed by {@link #ALL}.
 */
public enum NotificationFilter {
    ALL(null),
    LIKES(NotificationCategory.LIKES),
    COMMENTS(NotificationCategory.COMMENTS),
    COLLABORATIONS(NotificationCategory.COLLABORATIONS);

    private final NotificationCategory category;

    NotificationFilter(NotificationCategory category) {
        this.category = category;
    }

    /** No filter means {@link #ALL}; anything else must be one of the lowercase names. */
    public static NotificationFilter parseOptional(String raw) {
        if (raw == null) {
            return ALL;
        }
        for (var filter : values()) {
            if (filter.wireValue().equals(raw)) {
                return filter;
            }
        }
        throw new InvalidNotificationFilterException(
                "filter must be one of all, likes, comments, collaborations");
    }

    /** The category this filter lists; empty for {@link #ALL}. */
    public Optional<NotificationCategory> category() {
        return Optional.ofNullable(category);
    }

    public String wireValue() {
        return name().toLowerCase(Locale.ROOT);
    }
}
