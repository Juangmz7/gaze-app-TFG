package com.app.notificationservice.notification.infrastructure.events;

import java.util.Map;

import lombok.Builder;

/** Mirror of social-service's UserBioEventPayload. */
@Builder
public record UserBioEventPayload(
        String description,
        Map<String, String> socialMedia
) {
}
