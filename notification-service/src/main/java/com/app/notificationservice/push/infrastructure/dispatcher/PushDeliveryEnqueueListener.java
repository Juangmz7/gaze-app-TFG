package com.app.notificationservice.push.infrastructure.dispatcher;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.app.notificationservice.notification.domain.events.NotificationCreatedDomainEvent;
import com.app.notificationservice.push.application.usecase.EnqueuePushDeliveriesUseCase;

/**
 * Synchronous listener: it runs while {@code CreateNotificationUseCase} publishes the event, inside the
 * notification's transaction (which holds the lock of its inbox item), so the push of the item is scheduled,
 * and commits or rolls back, with the activity.
 */
@Component
@RequiredArgsConstructor
public class PushDeliveryEnqueueListener {

    private final EnqueuePushDeliveriesUseCase enqueuePushDeliveriesUseCase;

    @EventListener
    public void onNotificationCreated(NotificationCreatedDomainEvent event) {
        enqueuePushDeliveriesUseCase.enqueue(event.groupId());
    }
}
