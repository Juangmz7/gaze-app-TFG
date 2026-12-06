package com.app.notificationservice.notification.domain.events;

import java.util.UUID;

/** A notification was inserted and aggregated into its inbox item (group) in the publishing transaction. */
public record NotificationCreatedDomainEvent(UUID notificationId, UUID groupId) {

    public NotificationCreatedDomainEvent {
        if (notificationId == null || groupId == null) {
            throw new IllegalArgumentException("notificationId and groupId must not be null");
        }
    }
}
