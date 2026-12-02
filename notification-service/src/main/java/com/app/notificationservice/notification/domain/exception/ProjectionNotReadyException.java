package com.app.notificationservice.notification.domain.exception;

import java.util.UUID;

import com.app.notificationservice.shared.domain.exception.DomainException;

/**
 * The read-model row an event refers to (post, comment, collab) has not been projected yet. Not an
 * IllegalArgumentException on purpose: the listener's retry interceptor retries it, and the message
 * goes to the DLQ only when the retries are exhausted.
 */
public class ProjectionNotReadyException extends DomainException {

    public ProjectionNotReadyException(String projection, UUID id) {
        super(String.format("The %s %s is not in the read model yet", projection, id));
    }
}
