package com.app.notificationservice.content.domain.model;

import java.util.UUID;

/** What the notification rules need to know about a collab; the owner is null for a tombstone. */
public record CollabReadModel(UUID collabId, UUID ownerId, boolean deleted) {
}
