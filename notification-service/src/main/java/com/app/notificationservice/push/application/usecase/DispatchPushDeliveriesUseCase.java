package com.app.notificationservice.push.application.usecase;

import java.time.Instant;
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
 * and render (one short read), call the provider port with no transaction open, record the outcome (own
 * short transaction, guarded by the claim's attempts). Deliberately not {@code @Transactional}.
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

    /** Low-latency path: the deliveries of one notification right after its transaction committed. */
    public int dispatchNotification(UUID notificationId) {
        var dispatched = 0;
        for (int i = 0; i < pushDispatchPolicy.batchSize(); i++) {
            var claimed = pushDeliveryRepository.claimNextPending(notificationId);
            if (claimed.isEmpty()) {
                break;
            }
            dispatch(claimed.get());
            dispatched++;
        }
        return dispatched;
    }

    /** Recovery path: due deliveries and expired leases, whatever their notification. */
    public int dispatchDue() {
        var lockedBefore = Instant.now().minus(pushDispatchPolicy.lockTimeout());
        var dispatched = 0;
        for (int i = 0; i < pushDispatchPolicy.batchSize(); i++) {
            var claimed = pushDeliveryRepository.claimNextDue(lockedBefore);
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

    /** The notification may have been deleted (undo, block) and the device unregistered or moved since enqueueing. */
    private static Optional<String> skipReason(Optional<PushDeliveryView> view) {
        if (view.isEmpty()) {
            return Optional.of("delivery no longer exists");
        }
        if (!view.get().notificationExists()) {
            return Optional.of("notification deleted");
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
            log.warn("Push sender failed for delivery {} of notification {}: {}",
                    delivery.id(), delivery.notificationId(), exceptionTypes(exception));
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
        pushDeliveryRepository.markSent(delivery.id());
        log.info("Sent push delivery {} of notification {} to device {} (attempt {})",
                delivery.id(), delivery.notificationId(), delivery.deviceId(), delivery.attempts());
    }

    private void retryOrFail(PushDelivery delivery, String reason) {
        var maxAttempts = pushDispatchPolicy.maxAttempts();
        if (delivery.attempts() >= maxAttempts) {
            log.error("Push delivery {} of notification {} moved to FAILED after {} attempts: {}",
                    delivery.id(), delivery.notificationId(), delivery.attempts(), reason);
            warnIfNotReleased(delivery, pushDeliveryRepository.markFailed(delivery, reason));
            return;
        }

        var nextAttemptAt = Instant.now().plus(pushDispatchPolicy.backoff().delayAfter(delivery.attempts()));
        log.warn("Push delivery {} of notification {} failed (attempt {}/{}), retrying at {}: {}",
                delivery.id(), delivery.notificationId(), delivery.attempts(), maxAttempts, nextAttemptAt, reason);
        warnIfNotReleased(delivery, pushDeliveryRepository.markForRetry(delivery, nextAttemptAt, reason));
    }

    private void failAndDeactivateDevice(PushDelivery delivery, String reason) {
        warnIfNotReleased(delivery, pushDeliveryRepository.markFailed(delivery, reason));
        var deactivated = userDeviceRepository.deactivate(delivery.deviceId());
        log.warn("Push delivery {} of notification {} FAILED, the provider rejected the token of device {} "
                        + "(deactivated: {}): {}",
                delivery.id(), delivery.notificationId(), delivery.deviceId(), deactivated, reason);
    }

    private void fail(PushDelivery delivery, String reason) {
        log.error("Push delivery {} of notification {} moved to FAILED, permanent provider failure: {}",
                delivery.id(), delivery.notificationId(), reason);
        warnIfNotReleased(delivery, pushDeliveryRepository.markFailed(delivery, reason));
    }

    private void skip(PushDelivery delivery, String reason) {
        log.info("Skipped push delivery {} of notification {} to device {}: {}",
                delivery.id(), delivery.notificationId(), delivery.deviceId(), reason);
        warnIfNotReleased(delivery, pushDeliveryRepository.markSkipped(delivery, reason));
    }

    private static void warnIfNotReleased(PushDelivery delivery, boolean released) {
        if (!released) {
            log.warn("Push delivery claim expired before its outcome was recorded, left to the current owner: "
                    + "id={} attempt={}", delivery.id(), delivery.attempts());
        }
    }
}
