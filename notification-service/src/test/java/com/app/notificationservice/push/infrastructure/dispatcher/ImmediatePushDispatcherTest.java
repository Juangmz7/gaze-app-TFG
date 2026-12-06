package com.app.notificationservice.push.infrastructure.dispatcher;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;

import com.app.notificationservice.notification.domain.events.NotificationCreatedDomainEvent;
import com.app.notificationservice.push.application.usecase.DispatchPushDeliveriesUseCase;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ImmediatePushDispatcherTest {

    private static final UUID NOTIFICATION_ID = UUID.randomUUID();
    private static final UUID GROUP_ID = UUID.randomUUID();
    private static final NotificationCreatedDomainEvent EVENT =
            new NotificationCreatedDomainEvent(NOTIFICATION_ID, GROUP_ID);

    @Mock
    private DispatchPushDeliveriesUseCase dispatchPushDeliveriesUseCase;
    @Mock
    private TaskExecutor taskExecutor;

    @Test
    void shouldDispatchTheInboxItemOnTheTaskExecutorNotOnTheCallingThread() {
        var dispatcher = new ImmediatePushDispatcher(dispatchPushDeliveriesUseCase, taskExecutor);

        dispatcher.onNotificationCreated(EVENT);

        verify(taskExecutor).execute(any());
        verifyNoInteractions(dispatchPushDeliveriesUseCase);
    }

    @Test
    void shouldRunTheDispatchOfTheNotificationsInboxItemWhenTheExecutorRunsTheTask() {
        TaskExecutor runInline = Runnable::run;
        var dispatcher = new ImmediatePushDispatcher(dispatchPushDeliveriesUseCase, runInline);

        dispatcher.onNotificationCreated(EVENT);

        verify(dispatchPushDeliveriesUseCase).dispatchGroup(GROUP_ID);
    }

    @Test
    void shouldLeaveTheDeliveriesToTheScheduledDispatcherWhenTheDispatchFails() {
        TaskExecutor runInline = Runnable::run;
        var dispatcher = new ImmediatePushDispatcher(dispatchPushDeliveriesUseCase, runInline);
        when(dispatchPushDeliveriesUseCase.dispatchGroup(GROUP_ID))
                .thenThrow(new IllegalStateException("database down"));

        assertThatNoException().isThrownBy(
                () -> dispatcher.onNotificationCreated(EVENT));
    }

    @Test
    void shouldLeaveTheDeliveriesToTheScheduledDispatcherWhenTheExecutorRejectsTheTask() {
        var dispatcher = new ImmediatePushDispatcher(dispatchPushDeliveriesUseCase, taskExecutor);
        doThrow(new TaskRejectedException("shutting down")).when(taskExecutor).execute(any());

        assertThatNoException().isThrownBy(
                () -> dispatcher.onNotificationCreated(EVENT));
    }
}
