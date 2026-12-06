package com.app.notificationservice.notification.domain.model.valueobj;

import java.util.UUID;

import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;

public record RecipientId(UUID value) {

    public RecipientId {
        if (value == null) {
            throw new InvalidNotificationException("Recipient id must not be null");
        }
    }
}
