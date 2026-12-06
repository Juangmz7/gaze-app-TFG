package com.app.notificationservice.notification.domain.model.valueobj;

import java.util.UUID;

import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;

public record NotificationId(UUID value) {

    public NotificationId {
        if (value == null) {
            throw new InvalidNotificationException("Notification id must not be null");
        }
    }

    public static NotificationId generate() {
        return new NotificationId(UUID.randomUUID());
    }
}
