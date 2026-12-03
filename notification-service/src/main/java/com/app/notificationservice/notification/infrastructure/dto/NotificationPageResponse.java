package com.app.notificationservice.notification.infrastructure.dto;

import java.util.List;

/** {@code nextCursor} is null on the last page; {@code unreadCount} counts every category. */
public record NotificationPageResponse(List<NotificationItemResponse> items, String nextCursor, long unreadCount) {
}
