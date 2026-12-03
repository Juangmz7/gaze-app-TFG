package com.app.notificationservice.notification.application.dto;

import java.util.List;
import java.util.Objects;

import com.app.notificationservice.shared.domain.model.pagination.KeysetPosition;

/**
 * One inbox page and the caller's unread count (all categories). {@code nextPosition} is null on the last
 * page.
 */
public record NotificationPage(List<NotificationView> items, KeysetPosition nextPosition, long unreadCount) {

    public NotificationPage {
        Objects.requireNonNull(items, "items must not be null");
        items = List.copyOf(items);
    }
}
