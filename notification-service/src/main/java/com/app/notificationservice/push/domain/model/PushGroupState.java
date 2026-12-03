package com.app.notificationservice.push.domain.model;

import java.time.Instant;

/**
 * What the scheduling of an inbox item's push depends on, read in the transaction that adds the activity
 * (the group row is locked by then).
 *
 * @param coalesced        the item groups activity (false for the never-grouped collab types)
 * @param lastPushedAt     when a push of the item was last accepted by the provider, null if never
 * @param deliveryInFlight a delivery of the item is being sent right now (PROCESSING)
 * @param pendingSince     the earliest first_pending_at of the item's PENDING deliveries, null if none
 */
public record PushGroupState(
        boolean coalesced,
        Instant lastPushedAt,
        boolean deliveryInFlight,
        Instant pendingSince
) {

    public boolean hasUnfinishedDelivery() {
        return deliveryInFlight || pendingSince != null;
    }
}
