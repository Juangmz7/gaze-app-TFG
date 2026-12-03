package com.app.notificationservice.push.application.usecase;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.push.application.dto.PushGroupStatus;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;
import com.app.notificationservice.push.domain.model.PushGroupState;
import com.app.notificationservice.push.domain.model.PushGroupingPolicy;

/**
 * Schedules the push of an inbox item inside the transaction that adds an activity to it (MANDATORY), so a
 * crash after commit cannot lose it; nothing is sent here. The group row is already locked by that
 * transaction, so concurrent activity on the same item is scheduled one after the other: a burst keeps one
 * PENDING delivery per device whose due time follows {@link PushGroupingPolicy}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EnqueuePushDeliveriesUseCase {

    private final PushDeliveryRepository pushDeliveryRepository;
    private final PushGroupingPolicy pushGroupingPolicy;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public int enqueue(UUID groupId) {
        var status = pushDeliveryRepository.findGroupStatus(groupId);
        if (status.isEmpty()) {
            log.warn("No push scheduled for inbox item {}: it does not exist", groupId);
            return 0;
        }

        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var schedule = pushGroupingPolicy.schedule(toState(status.get()), now);
        var scheduled = pushDeliveryRepository.scheduleForActiveDevices(groupId, schedule, now);
        log.debug("Scheduled {} push deliveries of inbox item {} ({}), due at {}, pending since {}",
                scheduled, groupId, schedule.leadingEdge() ? "leading edge" : "coalesced", schedule.dueAt(),
                schedule.firstPendingAt());
        return scheduled;
    }

    private static PushGroupState toState(PushGroupStatus status) {
        return new PushGroupState(status.type().grouped(), status.lastPushedAt(), status.deliveryInFlight(),
                status.pendingSince());
    }
}
