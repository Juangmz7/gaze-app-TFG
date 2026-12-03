package com.app.notificationservice.push.infrastructure.repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.push.application.dto.PushDeliveryView;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;
import com.app.notificationservice.push.domain.enums.PushDeliveryStatus;
import com.app.notificationservice.push.domain.model.PushDelivery;
import com.app.notificationservice.push.infrastructure.mapper.PushDeliveryMapper;

@Repository
@RequiredArgsConstructor
public class PushDeliveryRepositoryImpl implements PushDeliveryRepository {

    private static final int MAX_ERROR_LENGTH = 1000;

    private final PushDeliveryJpaRepository pushDeliveryJpaRepository;
    private final PushDeliveryMapper pushDeliveryMapper;

    @Override
    public int enqueueForActiveDevices(UUID notificationId) {
        return pushDeliveryJpaRepository.enqueueForActiveDevices(notificationId);
    }

    @Override
    public Optional<PushDelivery> claimNextDue(Instant lockedBefore) {
        return pushDeliveryJpaRepository.claimNextDue(lockedBefore).map(pushDeliveryMapper::toDomain);
    }

    @Override
    public Optional<PushDelivery> claimNextPending(UUID notificationId) {
        return pushDeliveryJpaRepository.claimNextPending(notificationId).map(pushDeliveryMapper::toDomain);
    }

    @Override
    public Optional<PushDeliveryView> findView(UUID deliveryId) {
        return pushDeliveryJpaRepository.findView(deliveryId).map(pushDeliveryMapper::toView);
    }

    @Override
    public void markSent(UUID deliveryId) {
        pushDeliveryJpaRepository.markSent(deliveryId);
    }

    @Override
    public boolean markForRetry(PushDelivery delivery, Instant nextAttemptAt, String lastError) {
        return pushDeliveryJpaRepository.releaseForRetry(delivery.id(), delivery.attempts(),
                nextAttemptAt.truncatedTo(ChronoUnit.MICROS), truncate(lastError)) > 0;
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
        return pushDeliveryJpaRepository.deleteFinishedBefore(createdBefore, limit);
    }

    private boolean release(PushDelivery delivery, PushDeliveryStatus status, String lastError) {
        return pushDeliveryJpaRepository.release(
                delivery.id(), delivery.attempts(), status.name(), truncate(lastError)) > 0;
    }

    private static String truncate(String value) {
        return value == null || value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
