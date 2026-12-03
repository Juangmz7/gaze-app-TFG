package com.app.notificationservice.push.application.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.app.notificationservice.push.application.dto.PushDeliveryView;
import com.app.notificationservice.push.application.dto.PushGroupStatus;
import com.app.notificationservice.push.domain.model.PushDelivery;
import com.app.notificationservice.push.domain.model.PushSchedule;

/**
 * Delivery queue with the outbox's claim/lease rules, one delivery per inbox item (group) and device. Every
 * dispatcher-side operation runs in its own short transaction, so no transaction stays open while the
 * provider is called. Every instant comes from the caller (the service clock).
 */
public interface PushDeliveryRepository {

    /** The push side of the group, in the caller's transaction (which already holds the group's lock). */
    Optional<PushGroupStatus> findGroupStatus(UUID groupId);

    /**
     * One PENDING delivery per active device of the group's recipient, in the caller's transaction: inserted
     * with the schedule, or, when the device already has a PENDING one, that one moves to the schedule's due
     * time unless it is a retry waiting for its back-off or already due. Returns the rows written.
     */
    int scheduleForActiveDevices(UUID groupId, PushSchedule schedule, Instant now);

    /** Claims the next PENDING delivery due at {@code now}, or a PROCESSING one leased before {@code lockedBefore}. */
    Optional<PushDelivery> claimNextDue(Instant now, Instant lockedBefore);

    /** Claims the next PENDING delivery of one group due at {@code now} (immediate path after commit). */
    Optional<PushDelivery> claimNextPending(UUID groupId, Instant now);

    Optional<PushDeliveryView> findView(UUID deliveryId);

    /**
     * A provider-accepted send is true whoever reports it: not guarded by the claim. Also records it as the
     * group's last push (never moved backwards).
     */
    void markSent(UUID deliveryId, Instant sentAt);

    /**
     * Back to PENDING until {@code nextAttemptAt}; false when this claim no longer owns the row or when the
     * device already has a newer PENDING delivery of the group (that one will send the item).
     */
    boolean markForRetry(PushDelivery delivery, Instant nextAttemptAt, String lastError);

    /** Final FAILED; false when this claim no longer owns the row. */
    boolean markFailed(PushDelivery delivery, String lastError);

    /** Final SKIPPED (nothing sent); false when this claim no longer owns the row. */
    boolean markSkipped(PushDelivery delivery, String reason);

    /** Deletes up to {@code limit} SENT / FAILED / SKIPPED deliveries created before {@code createdBefore}. */
    int deleteFinishedBefore(Instant createdBefore, int limit);
}
