package com.app.notificationservice.push.domain.model;

import java.util.UUID;

/**
 * A claimed delivery of an inbox item (group) to one device: {@code attempts} counts this claim and guards
 * its release.
 */
public record PushDelivery(UUID id, UUID groupId, UUID deviceId, int attempts) {

    public PushDelivery {
        if (id == null || groupId == null || deviceId == null) {
            throw new IllegalArgumentException("Push delivery ids must not be null");
        }
        if (attempts < 1) {
            throw new IllegalArgumentException("A claimed push delivery has at least one attempt");
        }
    }
}
