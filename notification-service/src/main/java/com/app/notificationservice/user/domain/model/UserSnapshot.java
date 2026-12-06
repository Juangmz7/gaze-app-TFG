package com.app.notificationservice.user.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.app.notificationservice.user.domain.exception.InvalidUserReadModelException;

/**
 * State of a user as of {@code version} (the event's occurredAt). {@code pictureUrl} is the bare
 * blob URL (never a signed one); {@code accountStatus} is the producer's value, null when the event
 * does not carry it.
 */
public record UserSnapshot(UUID userId, String username, String pictureUrl, String accountStatus, Instant version) {

    public UserSnapshot {
        if (userId == null) {
            throw new InvalidUserReadModelException("userId must not be null");
        }
        if (version == null) {
            throw new InvalidUserReadModelException("version must not be null");
        }
        version = version.truncatedTo(ChronoUnit.MICROS);
    }
}
