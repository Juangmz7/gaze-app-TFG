package com.app.notificationservice.shared.domain.model.pagination;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Sort key of the last row of a keyset page ordered by {@code (sortedAt DESC, id DESC)}: for the inbox,
 * {@code sortedAt} is the item's {@code last_activity_at}. The next page starts strictly after it.
 */
public record KeysetPosition(Instant sortedAt, UUID id) {

    public KeysetPosition {
        Objects.requireNonNull(sortedAt, "sortedAt must not be null");
        Objects.requireNonNull(id, "id must not be null");
    }
}
