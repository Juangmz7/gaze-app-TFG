package com.app.notificationservice.content.application.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.app.notificationservice.content.domain.model.CollabReadModel;
import com.app.notificationservice.content.domain.model.CollabSnapshot;

public interface CollabReadModelRepository {

    /** Upserts the collab unless the stored row is newer or the collab is deleted. */
    boolean upsert(CollabSnapshot collab);

    /** Marks the collab deleted (inserting a tombstone with no owner if it was never projected). */
    void markDeleted(UUID collabId, Instant occurredAt);

    Optional<CollabReadModel> findById(UUID collabId);
}
