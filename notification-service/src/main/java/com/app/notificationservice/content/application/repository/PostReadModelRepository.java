package com.app.notificationservice.content.application.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.app.notificationservice.content.domain.model.PostReadModel;
import com.app.notificationservice.content.domain.model.PostSnapshot;

public interface PostReadModelRepository {

    /** Upserts the post unless the stored row is newer or the post is deleted. */
    boolean upsert(PostSnapshot post);

    /** Marks the post deleted (inserting a tombstone if it was never projected). */
    void markDeleted(UUID postId, UUID ownerId, Instant occurredAt);

    Optional<PostReadModel> findById(UUID postId);
}
