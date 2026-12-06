package com.app.notificationservice.user.domain.exception;

import com.app.notificationservice.shared.domain.exception.DomainException;

public class InvalidUserReadModelException extends DomainException {

    public InvalidUserReadModelException(String message) {
        super(message);
    }
}
