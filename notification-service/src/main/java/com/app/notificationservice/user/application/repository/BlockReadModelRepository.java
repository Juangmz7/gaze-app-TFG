package com.app.notificationservice.user.application.repository;

import java.time.Instant;
import java.util.UUID;

public interface BlockReadModelRepository {

    boolean insertIfAbsent(UUID blockerId, UUID blockedId, Instant createdAt);

    boolean delete(UUID blockerId, UUID blockedId);

    /** Whether either user blocks the other. */
    boolean existsBetween(UUID userId, UUID otherUserId);
}
