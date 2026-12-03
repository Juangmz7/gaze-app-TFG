package com.app.notificationservice.notification.domain.exception;

import com.app.notificationservice.shared.domain.exception.DomainException;

public class InvalidNotificationFilterException extends DomainException {

    public InvalidNotificationFilterException(String message) {
        super(message);
    }
}
