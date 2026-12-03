package com.app.notificationservice.notification.domain.model.valueobj;

import java.util.UUID;

import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;

public record NotificationGroupId(UUID value) {

    public NotificationGroupId {
        if (value == null) {
            throw new InvalidNotificationException("Notification group id must not be null");
        }
    }
}
