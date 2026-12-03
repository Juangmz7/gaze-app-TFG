package com.app.notificationservice.push.infrastructure.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;

/**
 * One push of one inbox item (notification group) to one device, claimed and released like an outbox row.
 * A burst of activity coalesces into the single PENDING row of each (group, device). The partial indexes
 * (unique PENDING row per group and device, unfinished rows) live in notification-service-prod.sql: JPA
 * cannot express them (a unique {@code @Index} with a WHERE option is rendered as an inline constraint).
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(
        name = "push_deliveries",
        indexes = @Index(name = "idx_push_deliveries_created_at", columnList = "created_at")
)
public class PushDeliveryEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "group_id", nullable = false, updatable = false)
    private UUID groupId;

    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PushDeliveryStatus status;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "locked_at")
    private Instant lockedAt;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "first_pending_at", nullable = false)
    private Instant firstPendingAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;
}
