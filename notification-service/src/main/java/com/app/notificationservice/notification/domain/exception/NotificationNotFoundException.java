package com.app.notificationservice.notification.domain.exception;

import java.util.UUID;

import com.app.notificationservice.shared.domain.exception.DomainException;

/**
 * The inbox item does not exist for the caller. Another user's item answers the same way (404, never 403),
 * so its existence does not leak.
 */
public class NotificationNotFoundException extends DomainException {

    public NotificationNotFoundException(UUID notificationId) {
        super(String.format("Notification not found: %s", notificationId));
    }
}
