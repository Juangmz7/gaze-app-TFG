package com.app.notificationservice.notification.domain.model.valueobj;

import java.util.UUID;

import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;

public record SourceEventId(UUID value) {

    public SourceEventId {
        if (value == null) {
            throw new InvalidNotificationException("Source Event id must not be null");
        }
    }
}
