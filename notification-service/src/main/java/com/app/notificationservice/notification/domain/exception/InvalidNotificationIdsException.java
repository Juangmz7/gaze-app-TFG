package com.app.notificationservice.notification.domain.exception;

import com.app.notificationservice.shared.domain.exception.DomainException;

public class InvalidNotificationIdsException extends DomainException {

    public InvalidNotificationIdsException(String message) {
        super(message);
    }
}
