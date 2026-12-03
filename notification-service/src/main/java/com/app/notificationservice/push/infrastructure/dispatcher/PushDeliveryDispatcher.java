package com.app.notificationservice.push.infrastructure.dispatcher;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.app.notificationservice.push.application.usecase.DispatchPushDeliveriesUseCase;

/**
 * Scheduled path: coalesced (trailing) deliveries once due, due retries, deliveries whose immediate dispatch
 * never ran (crash after commit) and expired leases. No ShedLock: claims use FOR UPDATE SKIP LOCKED, so every
 * instance can run it.
 */
@Component
@RequiredArgsConstructor
public class PushDeliveryDispatcher {

    private final DispatchPushDeliveriesUseCase dispatchPushDeliveriesUseCase;

    @Scheduled(
            fixedDelayString = "${notifications.push.dispatcher.fixed-delay-ms:10000}",
            initialDelayString = "${notifications.push.dispatcher.initial-delay-ms:10000}")
    public void dispatch() {
        dispatchPushDeliveriesUseCase.dispatchDue();
    }
}
