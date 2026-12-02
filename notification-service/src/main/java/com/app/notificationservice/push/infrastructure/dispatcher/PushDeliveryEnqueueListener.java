package com.app.notificationservice.push.infrastructure.dispatcher;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.app.notificationservice.notification.domain.events.NotificationCreatedDomainEvent;
import com.app.notificationservice.push.application.usecase.EnqueuePushDeliveriesUseCase;

/**
 * Synchronous listener: it runs while {@code CreateNotificationUseCase} publishes the event, inside the
 * notification's transaction, so the deliveries commit (or roll back) with the notification.
 */
@Component
@RequiredArgsConstructor
public class PushDeliveryEnqueueListener {

    private final EnqueuePushDeliveriesUseCase enqueuePushDeliveriesUseCase;

    @EventListener
    public void onNotificationCreated(NotificationCreatedDomainEvent event) {
        enqueuePushDeliveriesUseCase.enqueue(event.notificationId());
    }
}
