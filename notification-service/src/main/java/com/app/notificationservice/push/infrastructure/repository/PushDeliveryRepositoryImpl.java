package com.app.notificationservice.push.infrastructure.repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.push.application.dto.PushDeliveryView;
import com.app.notificationservice.push.application.dto.PushGroupStatus;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;
import com.app.notificationservice.push.domain.model.PushDelivery;
import com.app.notificationservice.push.domain.model.PushSchedule;
import com.app.notificationservice.push.infrastructure.mapper.PushDeliveryMapper;

@Slf4j
@Repository
@RequiredArgsConstructor
public class PushDeliveryRepositoryImpl implements PushDeliveryRepository {

    private static final int MAX_ERROR_LENGTH = 1000;

    private final PushDeliveryJpaRepository pushDeliveryJpaRepository;
    private final PushDeliveryMapper pushDeliveryMapper;

    @Override
    public Optional<PushGroupStatus> findGroupStatus(UUID groupId) {
        return pushDeliveryJpaRepository.findGroupStatus(groupId).map(pushDeliveryMapper::toStatus);
    }

    @Override
    public int scheduleForActiveDevices(UUID groupId, PushSchedule schedule, Instant now) {
        var dueAt = micros(schedule.dueAt());
        var at = micros(now);
        var rescheduled = pushDeliveryJpaRepository.reschedulePending(groupId, dueAt, at);
        var inserted = pushDeliveryJpaRepository.insertPendingForActiveDevices(groupId,
                micros(schedule.firstPendingAt()), dueAt, at);
        return rescheduled + inserted;
    }

    @Override
    public Optional<PushDelivery> claimNextDue(Instant now, Instant lockedBefore) {
        return pushDeliveryJpaRepository.claimNextDue(micros(now), micros(lockedBefore))
                .map(pushDeliveryMapper::toDomain);
    }

    @Override
    public Optional<PushDelivery> claimNextPending(UUID groupId, Instant now) {
        return pushDeliveryJpaRepository.claimNextPending(groupId, micros(now)).map(pushDeliveryMapper::toDomain);
    }

    @Override
    public Optional<PushDeliveryView> findView(UUID deliveryId) {
        return pushDeliveryJpaRepository.findView(deliveryId).map(pushDeliveryMapper::toView);
    }

    @Override
    public void markSent(UUID deliveryId, Instant sentAt) {
        pushDeliveryJpaRepository.markSent(deliveryId, micros(sentAt));
    }

    /*
     * The NOT EXISTS guard reads committed rows only: a PENDING sibling inserted by a transaction that commits
     * while this update waits makes it fail on the partial unique index instead. Both mean the same: a newer
     * PENDING delivery exists, this one is not retried.
     */
    @Override
    public boolean markForRetry(PushDelivery delivery, Instant nextAttemptAt, String lastError) {
        try {
            return pushDeliveryJpaRepository.releaseForRetry(delivery.id(), delivery.attempts(),
                    micros(nextAttemptAt), truncate(lastError)) > 0;
        } catch (DataIntegrityViolationException exception) {
            log.debug("Push delivery {} not put back to PENDING: the device got a newer pending delivery",
                    delivery.id());
            return false;
        }
    }

    @Override
    public boolean markFailed(PushDelivery delivery, String lastError) {
        return release(delivery, PushDeliveryStatus.FAILED, lastError);
    }

    @Override
    public boolean markSkipped(PushDelivery delivery, String reason) {
        return release(delivery, PushDeliveryStatus.SKIPPED, reason);
    }

    @Override
    public int deleteFinishedBefore(Instant createdBefore, int limit) {
        return pushDeliveryJpaRepository.deleteFinishedBefore(micros(createdBefore), limit);
    }

    private boolean release(PushDelivery delivery, PushDeliveryStatus status, String lastError) {
        return pushDeliveryJpaRepository.release(
                delivery.id(), delivery.attempts(), status.name(), truncate(lastError)) > 0;
    }

    private static Instant micros(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MICROS);
    }

    private static String truncate(String value) {
        return value == null || value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
