package com.app.notificationservice.notification.infrastructure.dto;

import java.util.UUID;

/** The post an item is about (the app's NotificationPost): caption and cover may be null. */
public record NotificationPostResponse(UUID postId, String caption, String coverThumbnailUrl) {
}
