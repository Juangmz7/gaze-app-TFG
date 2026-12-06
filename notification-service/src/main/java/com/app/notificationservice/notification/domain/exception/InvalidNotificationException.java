package com.app.notificationservice.notification.domain.exception;

import com.app.notificationservice.shared.domain.exception.DomainException;

public class InvalidNotificationException extends DomainException {

    public InvalidNotificationException(String message) {
        super(message);
    }
}
