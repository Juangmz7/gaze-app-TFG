package com.app.notificationservice.push.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import com.app.notificationservice.device.application.repository.UserDeviceRepository;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;
import com.app.notificationservice.push.application.dto.PushDeliveryView;
import com.app.notificationservice.push.application.policy.PushDispatchPolicy;
import com.app.notificationservice.push.application.port.PushMessage;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.application.port.PushSendResult;
import com.app.notificationservice.push.application.renderer.NotificationMessageRenderer;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;
import com.app.notificationservice.push.domain.model.PushDelivery;

/**
 * Sends claimed deliveries like the outbox relay publishes rows: claim (own short transaction), re-check
 * and render the inbox item as it is now (one short read), call the provider port with no transaction
 * open, record the outcome (own short transaction, guarded by the claim's attempts). Deliberately not
 * {@code @Transactional}. Every instant comes from the injected clock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DispatchPushDeliveriesUseCase {

    private static final int MAX_EXCEPTION_TYPES_LENGTH = 300;

    private final PushDeliveryRepository pushDeliveryRepository;
    private final UserDeviceRepository userDeviceRepository;
    private final PushNotificationSender pushNotificationSender;
    private final NotificationMessageRenderer notificationMessageRenderer;
    private final PushDispatchPolicy pushDispatchPolicy;
    private final Clock clock;

    /**
     * Low-latency path: the due deliveries of one inbox item right after an activity committed (the leading
     * edge; a coalesced delivery is not due yet and is left to the scheduled path).
     */
    public int dispatchGroup(UUID groupId) {
        var dispatched = 0;
        for (int i = 0; i < pushDispatchPolicy.batchSize(); i++) {
            var claimed = pushDeliveryRepository.claimNextPending(groupId, now());
            if (claimed.isEmpty()) {
                break;
            }
            dispatch(claimed.get());
            dispatched++;
        }
        return dispatched;
    }

    /** Scheduled path: due (coalesced) deliveries, retries and expired leases, whatever their item. */
    public int dispatchDue() {
        var now = now();
        var lockedBefore = now.minus(pushDispatchPolicy.lockTimeout());
        var dispatched = 0;
        for (int i = 0; i < pushDispatchPolicy.batchSize(); i++) {
            var claimed = pushDeliveryRepository.claimNextDue(now, lockedBefore);
            if (claimed.isEmpty()) {
                break;
            }
            dispatch(claimed.get());
            dispatched++;
        }
        if (dispatched > 0) {
            log.info("Scheduled push dispatcher handled {} deliveries", dispatched);
        }
        return dispatched;
    }

    private void dispatch(PushDelivery delivery) {
        var view = pushDeliveryRepository.findView(delivery.id());
        var skipReason = skipReason(view);
        if (skipReason.isPresent()) {
            skip(delivery, skipReason.get());
            return;
        }

        var message = toMessage(view.get());
        var result = send(delivery, message);
        record(delivery, result);
    }

    /**
     * Since it was scheduled, every activity of the item may have been removed (undo, block, deleted content),
     * the user may have opened it in the app, and the device may have been unregistered or moved.
     */
    private static Optional<String> skipReason(Optional<PushDeliveryView> view) {
        if (view.isEmpty()) {
            return Optional.of("delivery no longer exists");
        }
        if (!view.get().groupExists()) {
            return Optional.of("inbox item deleted");
        }
        if (view.get().readSinceFirstPending()) {
            return Optional.of("inbox item read in the app");
        }
        if (!view.get().deviceExists()) {
            return Optional.of("device unregistered");
        }
        if (!view.get().deviceActive()) {
            return Optional.of("device inactive");
        }
        if (!view.get().deviceOwnedByRecipient()) {
            return Optional.of("device registered by another user");
        }
        return Optional.empty();
    }

    private PushMessage toMessage(PushDeliveryView view) {
        var rendered = notificationMessageRenderer.render(view);
        return new PushMessage(
                new DeviceToken(view.token()),
                view.platform(),
                rendered.title(),
                rendered.body(),
                rendered.badge(),
                rendered.collapseKey(),
                rendered.data(),
                pushDispatchPolicy.timeToLive()
        );
    }

    private PushSendResult send(PushDelivery delivery, PushMessage message) {
        try {
            var result = pushNotificationSender.send(message);
            return result != null ? result : PushSendResult.retryableFailure("sender returned no result");
        } catch (RuntimeException exception) {
            log.warn("Push sender failed for delivery {} of inbox item {}: {}",
                    delivery.id(), delivery.groupId(), exceptionTypes(exception));
            return PushSendResult.retryableFailure(String.format("sender threw %s",
                    exception.getClass().getSimpleName()));
        }
    }

    /**
     * Class names of the exception and its causes only: provider errors often echo the device token in
     * their message, so neither the message nor the stack trace may reach the logs.
     */
    private static String exceptionTypes(Throwable exception) {
        var types = new StringJoiner(" <- ");
        for (var current = exception; current != null && types.length() < MAX_EXCEPTION_TYPES_LENGTH;
                current = current.getCause() == current ? null : current.getCause()) {
            types.add(current.getClass().getSimpleName());
        }
        return types.toString();
    }

    private void record(PushDelivery delivery, PushSendResult result) {
        switch (result.status()) {
            case SENT -> markSent(delivery);
            case RETRYABLE_FAILURE -> retryOrFail(delivery, result.reason());
            case INVALID_TOKEN -> failAndDeactivateDevice(delivery, result.reason());
            case PERMANENT_FAILURE -> fail(delivery, result.reason());
            case SKIPPED -> skip(delivery, result.reason());
        }
    }

    private void markSent(PushDelivery delivery) {
        pushDeliveryRepository.markSent(delivery.id(), now());
        log.info("Sent push delivery {} of inbox item {} to device {} (attempt {})",
                delivery.id(), delivery.groupId(), delivery.deviceId(), delivery.attempts());
    }

    private void retryOrFail(PushDelivery delivery, String reason) {
        var maxAttempts = pushDispatchPolicy.maxAttempts();
        if (delivery.attempts() >= maxAttempts) {
            log.error("Push delivery {} of inbox item {} moved to FAILED after {} attempts: {}",
                    delivery.id(), delivery.groupId(), delivery.attempts(), reason);
            warnIfNotReleased(delivery, pushDeliveryRepository.markFailed(delivery, reason));
            return;
        }

        var nextAttemptAt = now().plus(pushDispatchPolicy.backoff().delayAfter(delivery.attempts()));
        if (pushDeliveryRepository.markForRetry(delivery, nextAttemptAt, reason)) {
            log.warn("Push delivery {} of inbox item {} failed (attempt {}/{}), retrying at {}: {}",
                    delivery.id(), delivery.groupId(), delivery.attempts(), maxAttempts, nextAttemptAt, reason);
            return;
        }
        supersede(delivery, reason);
    }

    /**
     * Not put back to PENDING: either the claim expired, or new activity already gave the device a newer
     * PENDING delivery of the item, which will send it rendered as it is then.
     */
    private void supersede(PushDelivery delivery, String reason) {
        var superseded = pushDeliveryRepository.markSkipped(delivery,
                String.format("superseded by a newer pending delivery after a retryable failure: %s", reason));
        if (superseded) {
            log.info("Push delivery {} of inbox item {} failed (attempt {}) and is not retried: a newer pending "
                    + "delivery to device {} will send the item: {}",
                    delivery.id(), delivery.groupId(), delivery.attempts(), delivery.deviceId(), reason);
            return;
        }
        warnIfNotReleased(delivery, false);
    }

    private void failAndDeactivateDevice(PushDelivery delivery, String reason) {
        warnIfNotReleased(delivery, pushDeliveryRepository.markFailed(delivery, reason));
        var deactivated = userDeviceRepository.deactivate(delivery.deviceId());
        log.warn("Push delivery {} of inbox item {} FAILED, the provider rejected the token of device {} "
                        + "(deactivated: {}): {}",
                delivery.id(), delivery.groupId(), delivery.deviceId(), deactivated, reason);
    }

    private void fail(PushDelivery delivery, String reason) {
        log.error("Push delivery {} of inbox item {} moved to FAILED, permanent provider failure: {}",
                delivery.id(), delivery.groupId(), reason);
        warnIfNotReleased(delivery, pushDeliveryRepository.markFailed(delivery, reason));
    }

    private void skip(PushDelivery delivery, String reason) {
        log.info("Skipped push delivery {} of inbox item {} to device {}: {}",
                delivery.id(), delivery.groupId(), delivery.deviceId(), reason);
        warnIfNotReleased(delivery, pushDeliveryRepository.markSkipped(delivery, reason));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void warnIfNotReleased(PushDelivery delivery, boolean released) {
        if (!released) {
            log.warn("Push delivery claim expired before its outcome was recorded, left to the current owner: "
                    + "id={} attempt={}", delivery.id(), delivery.attempts());
        }
    }
}
