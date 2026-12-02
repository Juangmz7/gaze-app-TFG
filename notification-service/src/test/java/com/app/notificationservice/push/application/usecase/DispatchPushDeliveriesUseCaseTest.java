package com.app.notificationservice.push.application.usecase;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import com.app.notificationservice.device.application.repository.UserDeviceRepository;
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.push.application.dto.PushDeliveryView;
import com.app.notificationservice.push.application.policy.PushDispatchPolicy;
import com.app.notificationservice.push.application.port.PushMessage;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.application.port.PushSendResult;
import com.app.notificationservice.push.application.renderer.NotificationMessageRenderer;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;
import com.app.notificationservice.push.domain.model.PushDelivery;
import com.app.notificationservice.push.domain.model.RetryBackoff;
import com.app.notificationservice.push.testutil.PushDeliveryViewMother;

import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.DELIVERY_ID;
import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.DEVICE_ID;
import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.NOTIFICATION_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispatchPushDeliveriesUseCaseTest {

    private static final int MAX_ATTEMPTS = 3;
    private static final Duration INITIAL_BACKOFF = Duration.ofSeconds(30);
    private static final Duration TTL = Duration.ofHours(12);

    @Mock
    private PushDeliveryRepository pushDeliveryRepository;
    @Mock
    private UserDeviceRepository userDeviceRepository;
    @Mock
    private PushNotificationSender pushNotificationSender;

    private final Logger logger = (Logger) LoggerFactory.getLogger(DispatchPushDeliveriesUseCase.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private DispatchPushDeliveriesUseCase useCase;

    @BeforeEach
    void setUp() {
        var policy = new PushDispatchPolicy(10, MAX_ATTEMPTS, Duration.ofSeconds(60),
                new RetryBackoff(INITIAL_BACKOFF, Duration.ofMinutes(10)), TTL);
        useCase = new DispatchPushDeliveriesUseCase(pushDeliveryRepository, userDeviceRepository,
                pushNotificationSender, new NotificationMessageRenderer(), policy);
        logger.addAppender(logs);
        logs.start();
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(logs);
        logs.stop();
    }

    @Test
    void shouldSendTheRenderedMessageAndMarkTheDeliverySent() {
        givenClaimed(delivery(1), PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.sent());

        var dispatched = useCase.dispatchNotification(NOTIFICATION_ID);

        assertThat(dispatched).isEqualTo(1);
        var message = sentMessage();
        assertThat(message.token().value()).isEqualTo(PushDeliveryViewMother.TOKEN);
        assertThat(message.platform()).isEqualTo(DevicePlatform.IOS);
        assertThat(message.title()).isEqualTo("New like");
        assertThat(message.body()).isEqualTo("alice liked your post");
        assertThat(message.badge()).isEqualTo((int) PushDeliveryViewMother.UNREAD_COUNT);
        assertThat(message.timeToLive()).isEqualTo(TTL);
        assertThat(message.data()).containsEntry("notificationId", NOTIFICATION_ID.toString());
        verify(pushDeliveryRepository).markSent(DELIVERY_ID);
    }

    @Test
    void shouldReleaseARetryableFailureBackToPendingWithABackedOffNextAttempt() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.retryableFailure("throttled"));
        when(pushDeliveryRepository.markForRetry(eq(delivery), any(), eq("throttled"))).thenReturn(true);
        var before = Instant.now();

        useCase.dispatchNotification(NOTIFICATION_ID);

        var nextAttemptAt = ArgumentCaptor.forClass(Instant.class);
        verify(pushDeliveryRepository).markForRetry(eq(delivery), nextAttemptAt.capture(), eq("throttled"));
        assertThat(nextAttemptAt.getValue())
                .isAfterOrEqualTo(before.plus(INITIAL_BACKOFF))
                .isBeforeOrEqualTo(Instant.now().plus(INITIAL_BACKOFF));
        verify(pushDeliveryRepository, never()).markFailed(any(), anyString());
    }

    @Test
    void shouldMoveARetryableFailureToFailedOnceAttemptsAreExhausted() {
        var delivery = delivery(MAX_ATTEMPTS);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.retryableFailure("unavailable"));
        when(pushDeliveryRepository.markFailed(delivery, "unavailable")).thenReturn(true);

        useCase.dispatchNotification(NOTIFICATION_ID);

        verify(pushDeliveryRepository).markFailed(delivery, "unavailable");
        verify(pushDeliveryRepository, never()).markForRetry(any(), any(), anyString());
    }

    @Test
    void shouldFailTheDeliveryAndDeactivateTheDeviceOnAnInvalidToken() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.invalidToken("unregistered"));
        when(pushDeliveryRepository.markFailed(delivery, "unregistered")).thenReturn(true);

        useCase.dispatchNotification(NOTIFICATION_ID);

        verify(pushDeliveryRepository).markFailed(delivery, "unregistered");
        verify(userDeviceRepository).deactivate(DEVICE_ID);
    }

    @Test
    void shouldFailWithoutRetryOnAPermanentFailure() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.permanentFailure("payload rejected"));
        when(pushDeliveryRepository.markFailed(delivery, "payload rejected")).thenReturn(true);

        useCase.dispatchNotification(NOTIFICATION_ID);

        verify(pushDeliveryRepository).markFailed(delivery, "payload rejected");
        verify(pushDeliveryRepository, never()).markForRetry(any(), any(), anyString());
        verifyNoInteractions(userDeviceRepository);
    }

    @Test
    void shouldCloseTheDeliveryAsSkippedWhenTheSenderSkipsIt() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.skipped("push disabled"));
        when(pushDeliveryRepository.markSkipped(delivery, "push disabled")).thenReturn(true);

        useCase.dispatchNotification(NOTIFICATION_ID);

        verify(pushDeliveryRepository).markSkipped(delivery, "push disabled");
    }

    @Test
    void shouldTreatAnExceptionFromTheSenderAsARetryableFailure() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenThrow(new IllegalStateException("socket closed"));
        when(pushDeliveryRepository.markForRetry(eq(delivery), any(), anyString())).thenReturn(true);

        useCase.dispatchNotification(NOTIFICATION_ID);

        verify(pushDeliveryRepository).markForRetry(eq(delivery), any(), eq("sender threw IllegalStateException"));
    }

    @Test
    void shouldNeverLogTheMessageOrStackTraceOfASenderExceptionBecauseItMayEchoTheToken() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        var tokenEcho = String.format("%s is not a registered push notification recipient",
                PushDeliveryViewMother.TOKEN);
        when(pushNotificationSender.send(any())).thenThrow(
                new IllegalStateException(tokenEcho, new IllegalArgumentException(PushDeliveryViewMother.TOKEN)));
        when(pushDeliveryRepository.markForRetry(eq(delivery), any(), anyString())).thenReturn(true);

        useCase.dispatchNotification(NOTIFICATION_ID);

        assertThat(logs.list).isNotEmpty().allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(PushDeliveryViewMother.TOKEN);
            assertThat(event.getThrowableProxy()).isNull();
        });
        assertThat(logs.list).extracting(ILoggingEvent::getFormattedMessage)
                .anySatisfy(message -> assertThat(message)
                        .contains("Push sender failed")
                        .endsWith("IllegalStateException <- IllegalArgumentException"));
    }

    @Test
    void shouldSkipADeletedNotificationWithoutCallingTheSender() {
        assertSkippedWithoutSending(PushDeliveryViewMother.notificationDeleted(), "notification deleted");
    }

    @Test
    void shouldSkipAnInactiveDeviceWithoutCallingTheSender() {
        assertSkippedWithoutSending(PushDeliveryViewMother.deviceInactive(), "device inactive");
    }

    @Test
    void shouldSkipAnUnregisteredDeviceWithoutCallingTheSender() {
        assertSkippedWithoutSending(PushDeliveryViewMother.deviceUnregistered(), "device unregistered");
    }

    @Test
    void shouldSkipADeviceNowOwnedByAnotherUserWithoutCallingTheSender() {
        assertSkippedWithoutSending(PushDeliveryViewMother.deviceOwnedBy(UUID.randomUUID()),
                "device registered by another user");
    }

    @Test
    void shouldDispatchEveryDeliveryOfTheNotificationUntilNoneIsLeft() {
        var first = new PushDelivery(UUID.randomUUID(), NOTIFICATION_ID, DEVICE_ID, 1);
        var second = new PushDelivery(UUID.randomUUID(), NOTIFICATION_ID, DEVICE_ID, 1);
        when(pushDeliveryRepository.claimNextPending(NOTIFICATION_ID))
                .thenReturn(Optional.of(first), Optional.of(second), Optional.empty());
        when(pushDeliveryRepository.findView(any())).thenReturn(Optional.of(PushDeliveryViewMother.postLike()));
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.sent());

        var dispatched = useCase.dispatchNotification(NOTIFICATION_ID);

        assertThat(dispatched).isEqualTo(2);
        verify(pushDeliveryRepository).markSent(first.id());
        verify(pushDeliveryRepository).markSent(second.id());
    }

    @Test
    void shouldClaimDueDeliveriesWithTheLeaseTimeoutAndStopAtTheBatchSize() {
        when(pushDeliveryRepository.claimNextDue(any())).thenReturn(Optional.of(delivery(1)));
        when(pushDeliveryRepository.findView(DELIVERY_ID)).thenReturn(Optional.of(PushDeliveryViewMother.postLike()));
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.sent());
        var before = Instant.now();

        var dispatched = useCase.dispatchDue();

        assertThat(dispatched).isEqualTo(10);
        var lockedBefore = ArgumentCaptor.forClass(Instant.class);
        verify(pushDeliveryRepository, times(10)).claimNextDue(lockedBefore.capture());
        assertThat(lockedBefore.getValue())
                .isAfterOrEqualTo(before.minusSeconds(60))
                .isBeforeOrEqualTo(Instant.now().minusSeconds(60));
    }

    @Test
    void shouldDoNothingWhenNothingIsDue() {
        when(pushDeliveryRepository.claimNextDue(any())).thenReturn(Optional.empty());

        assertThat(useCase.dispatchDue()).isZero();
        verifyNoInteractions(pushNotificationSender);
    }

    private void assertSkippedWithoutSending(PushDeliveryView view, String reason) {
        var delivery = delivery(1);
        givenClaimed(delivery, view);
        when(pushDeliveryRepository.markSkipped(delivery, reason)).thenReturn(true);

        useCase.dispatchNotification(NOTIFICATION_ID);

        verify(pushDeliveryRepository).markSkipped(delivery, reason);
        verifyNoInteractions(pushNotificationSender);
        verify(pushDeliveryRepository, never()).markSent(any());
    }

    private void givenClaimed(PushDelivery delivery, PushDeliveryView view) {
        when(pushDeliveryRepository.claimNextPending(NOTIFICATION_ID))
                .thenReturn(Optional.of(delivery), Optional.empty());
        when(pushDeliveryRepository.findView(delivery.id())).thenReturn(Optional.of(view));
    }

    private PushMessage sentMessage() {
        var message = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushNotificationSender).send(message.capture());
        return message.getValue();
    }

    private static PushDelivery delivery(int attempts) {
        return new PushDelivery(DELIVERY_ID, NOTIFICATION_ID, DEVICE_ID, attempts);
    }
}
