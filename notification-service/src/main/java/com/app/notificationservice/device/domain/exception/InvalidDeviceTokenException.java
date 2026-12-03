package com.app.notificationservice.device.domain.exception;

import com.app.notificationservice.shared.domain.exception.DomainException;

public class InvalidDeviceTokenException extends DomainException {

    public InvalidDeviceTokenException(String message) {
        super(message);
    }
}
