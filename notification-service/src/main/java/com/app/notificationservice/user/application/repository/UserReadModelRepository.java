package com.app.notificationservice.user.application.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.app.notificationservice.user.domain.model.UserAccountStatus;
import com.app.notificationservice.user.domain.model.UserSnapshot;

public interface UserReadModelRepository {

    /** Inserts a new user; an existing row only takes the username, and only from a newer event. */
    boolean register(UserSnapshot user);

    /** Upserts the user unless the stored row is newer or the user is deleted. */
    boolean update(UserSnapshot user);

    /** Marks the user DELETED (inserting a tombstone if the user was never projected). */
    void markDeleted(UUID userId, Instant occurredAt);

    Optional<UserAccountStatus> findAccountStatus(UUID userId);
}
