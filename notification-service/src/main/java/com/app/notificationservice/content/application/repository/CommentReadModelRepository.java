package com.app.notificationservice.content.application.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.app.notificationservice.content.domain.model.CommentReadModel;
import com.app.notificationservice.content.domain.model.CommentSnapshot;

public interface CommentReadModelRepository {

    /** Upserts the comment unless the stored row is newer or the comment is deleted. */
    boolean upsert(CommentSnapshot comment);

    /** Marks the comment deleted (inserting a tombstone if it was never projected). */
    void markDeleted(UUID commentId, UUID postId, UUID authorId, Instant occurredAt);

    Optional<CommentReadModel> findById(UUID commentId);
}
