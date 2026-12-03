package com.app.notificationservice.push.application.usecase;

import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.push.application.repository.PushDeliveryRepository;

/**
 * Writes the deliveries of a new notification inside the transaction that creates it (MANDATORY), so a
 * crash after commit cannot lose them; nothing is sent here.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EnqueuePushDeliveriesUseCase {

    private final PushDeliveryRepository pushDeliveryRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public int enqueue(UUID notificationId) {
        var enqueued = pushDeliveryRepository.enqueueForActiveDevices(notificationId);
        log.debug("Enqueued {} push deliveries for notification {}", enqueued, notificationId);
        return enqueued;
    }
}
