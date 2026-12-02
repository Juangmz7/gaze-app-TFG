package com.app.notificationservice.notification.domain.model.valueobj;

import java.util.UUID;

import com.app.notificationservice.notification.domain.exception.InvalidNotificationException;

public record ActorId(UUID value) {

    public ActorId {
        if (value == null) {
            throw new InvalidNotificationException("Actor id must not be null");
        }
    }
}
