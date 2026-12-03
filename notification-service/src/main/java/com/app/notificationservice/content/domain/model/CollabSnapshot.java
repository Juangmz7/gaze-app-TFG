package com.app.notificationservice.content.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.app.notificationservice.content.domain.exception.InvalidContentReadModelException;

/** State of a collab as of {@code version}; {@code status} is the producer's value. */
public record CollabSnapshot(UUID collabId, UUID ownerId, String title, String status, Instant version) {

    public CollabSnapshot {
        if (collabId == null) {
            throw new InvalidContentReadModelException("collabId must not be null");
        }
        if (ownerId == null) {
            throw new InvalidContentReadModelException("ownerId must not be null");
        }
        if (version == null) {
            throw new InvalidContentReadModelException("version must not be null");
        }
        version = version.truncatedTo(ChronoUnit.MICROS);
    }
}
