package com.app.notificationservice.notification.domain.events;

import java.util.UUID;

public record NotificationCreatedDomainEvent(UUID notificationId) {

    public NotificationCreatedDomainEvent {
        if (notificationId == null) {
            throw new IllegalArgumentException("notificationId must not be null");
        }
    }
}
