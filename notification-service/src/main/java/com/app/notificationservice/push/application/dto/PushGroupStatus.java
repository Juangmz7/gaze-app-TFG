package com.app.notificationservice.push.application.dto;

import java.time.Instant;

import com.app.notificationservice.notification.domain.enums.NotificationType;

/**
 * The push side of an inbox item, read in the transaction that adds an activity to it: its type, its last
 * accepted push, whether one of its deliveries is being sent and the earliest first_pending_at of its
 * PENDING deliveries (null when none).
 */
public record PushGroupStatus(
        NotificationType type,
        Instant lastPushedAt,
        boolean deliveryInFlight,
        Instant pendingSince
) {
}
