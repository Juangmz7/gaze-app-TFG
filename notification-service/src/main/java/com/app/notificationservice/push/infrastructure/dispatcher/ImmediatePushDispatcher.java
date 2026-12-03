package com.app.notificationservice.push.infrastructure.dispatcher;

import java.util.UUID;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.app.notificationservice.notification.domain.events.NotificationCreatedDomainEvent;
import com.app.notificationservice.push.application.usecase.DispatchPushDeliveriesUseCase;

/**
 * Low-latency path: once the notification and its deliveries committed, send them right away. The
 * AFTER_COMMIT phase still runs on the RabbitMQ listener thread with the finished transaction bound, so
 * the work is handed to the application task executor; the scheduled dispatcher covers any failure.
 */
@Slf4j
@Component
public class ImmediatePushDispatcher {

    private final DispatchPushDeliveriesUseCase dispatchPushDeliveriesUseCase;
    private final TaskExecutor taskExecutor;

    public ImmediatePushDispatcher(
            DispatchPushDeliveriesUseCase dispatchPushDeliveriesUseCase,
            @Qualifier(TaskExecutionAutoConfiguration.APPLICATION_TASK_EXECUTOR_BEAN_NAME) TaskExecutor taskExecutor) {
        this.dispatchPushDeliveriesUseCase = dispatchPushDeliveriesUseCase;
        this.taskExecutor = taskExecutor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotificationCreated(NotificationCreatedDomainEvent event) {
        try {
            taskExecutor.execute(() -> dispatch(event.notificationId()));
        } catch (RuntimeException exception) {
            log.warn("Immediate push dispatch of notification {} not started, the scheduled dispatcher will send it",
                    event.notificationId(), exception);
        }
    }

    private void dispatch(UUID notificationId) {
        try {
            dispatchPushDeliveriesUseCase.dispatchNotification(notificationId);
        } catch (RuntimeException exception) {
            log.warn("Immediate push dispatch of notification {} failed, the scheduled dispatcher will retry it",
                    notificationId, exception);
        }
    }
}
