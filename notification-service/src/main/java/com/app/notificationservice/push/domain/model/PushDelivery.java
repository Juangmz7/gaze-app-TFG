package com.app.notificationservice.push.domain.model;

import java.util.UUID;

/** A claimed delivery: {@code attempts} counts this claim and guards its release. */
public record PushDelivery(UUID id, UUID notificationId, UUID deviceId, int attempts) {

    public PushDelivery {
        if (id == null || notificationId == null || deviceId == null) {
            throw new IllegalArgumentException("Push delivery ids must not be null");
        }
        if (attempts < 1) {
            throw new IllegalArgumentException("A claimed push delivery has at least one attempt");
        }
    }
}
