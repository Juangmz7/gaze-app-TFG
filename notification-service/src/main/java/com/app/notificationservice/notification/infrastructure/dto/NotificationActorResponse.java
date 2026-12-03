package com.app.notificationservice.notification.infrastructure.dto;

import java.util.UUID;

/** The latest actor of an item (the app's UserSummary); username and pictureUrl are null when unknown. */
public record NotificationActorResponse(UUID userId, String username, String pictureUrl) {
}
