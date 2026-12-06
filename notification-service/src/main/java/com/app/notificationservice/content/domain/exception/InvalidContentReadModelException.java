package com.app.notificationservice.content.domain.exception;

import com.app.notificationservice.shared.domain.exception.DomainException;

public class InvalidContentReadModelException extends DomainException {

    public InvalidContentReadModelException(String message) {
        super(message);
    }
}
