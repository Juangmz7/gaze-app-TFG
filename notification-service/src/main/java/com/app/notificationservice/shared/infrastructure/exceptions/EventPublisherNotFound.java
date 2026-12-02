package com.app.notificationservice.shared.infrastructure.exceptions;


public class EventPublisherNotFound extends RuntimeException {

    public EventPublisherNotFound(String message) {
        super(message);
    }
}

