package com.app.notificationservice.push.application.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.app.notificationservice.push.application.dto.PushDeliveryView;
import com.app.notificationservice.push.domain.model.PushDelivery;

/**
 * Delivery queue with the outbox's claim/lease rules. Every dispatcher-side operation runs in its own
 * short transaction, so no transaction stays open while the provider is called.
 */
public interface PushDeliveryRepository {

    /** One PENDING delivery per active device of the notification's recipient, in the caller's transaction. */
    int enqueueForActiveDevices(UUID notificationId);

    /** Claims the next due PENDING delivery, or a PROCESSING one whose lease started before {@code lockedBefore}. */
    Optional<PushDelivery> claimNextDue(Instant lockedBefore);

    /** Claims the next due PENDING delivery of one notification (immediate path after commit). */
    Optional<PushDelivery> claimNextPending(UUID notificationId);

    Optional<PushDeliveryView> findView(UUID deliveryId);

    /** A provider-accepted send is true whoever reports it: not guarded by the claim. */
    void markSent(UUID deliveryId);

    /** Back to PENDING until {@code nextAttemptAt}; false when this claim no longer owns the row. */
    boolean markForRetry(PushDelivery delivery, Instant nextAttemptAt, String lastError);

    /** Final FAILED; false when this claim no longer owns the row. */
    boolean markFailed(PushDelivery delivery, String lastError);

    /** Final SKIPPED (nothing sent); false when this claim no longer owns the row. */
    boolean markSkipped(PushDelivery delivery, String reason);

    /** Deletes up to {@code limit} SENT / FAILED / SKIPPED deliveries created before {@code createdBefore}. */
    int deleteFinishedBefore(Instant createdBefore, int limit);
}
