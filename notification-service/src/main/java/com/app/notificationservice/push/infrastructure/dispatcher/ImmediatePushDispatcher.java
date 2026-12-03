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
 * Low-latency path: once an activity and the push schedule of its inbox item committed, send the deliveries
 * of the item that are due (the leading edge) right away; a coalesced delivery is due later and sent by the
 * scheduled dispatcher. The AFTER_COMMIT phase still runs on the RabbitMQ listener thread with the finished
 * transaction bound, so the work is handed to the application task executor; the scheduled dispatcher covers
 * any failure.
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
            taskExecutor.execute(() -> dispatch(event.groupId()));
        } catch (RuntimeException exception) {
            log.warn("Immediate push dispatch of inbox item {} not started, the scheduled dispatcher will send it",
                    event.groupId(), exception);
        }
    }

    private void dispatch(UUID groupId) {
        try {
            dispatchPushDeliveriesUseCase.dispatchGroup(groupId);
        } catch (RuntimeException exception) {
            log.warn("Immediate push dispatch of inbox item {} failed, the scheduled dispatcher will retry it",
                    groupId, exception);
        }
    }
}
