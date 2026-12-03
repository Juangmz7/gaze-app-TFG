package com.app.notificationservice.push.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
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
import static com.app.notificationservice.push.testutil.PushDeliveryViewMother.GROUP_ID;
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
    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00.123456789Z");
    private static final Instant NOW_MICROS = Instant.parse("2026-12-03T10:00:00.123456Z");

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
                pushNotificationSender, new NotificationMessageRenderer(), policy, Clock.fixed(NOW, ZoneOffset.UTC));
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

        var dispatched = useCase.dispatchGroup(GROUP_ID);

        assertThat(dispatched).isEqualTo(1);
        var message = sentMessage();
        assertThat(message.token().value()).isEqualTo(PushDeliveryViewMother.TOKEN);
        assertThat(message.platform()).isEqualTo(DevicePlatform.IOS);
        assertThat(message.title()).isEqualTo("New like");
        assertThat(message.body()).isEqualTo("alice liked your post");
        assertThat(message.badge()).isEqualTo((int) PushDeliveryViewMother.UNREAD_COUNT);
        assertThat(message.timeToLive()).isEqualTo(TTL);
        assertThat(message.collapseKey()).isEqualTo("group:" + GROUP_ID);
        assertThat(message.data()).containsEntry("notificationId", GROUP_ID.toString());
        verify(pushDeliveryRepository).markSent(DELIVERY_ID, NOW_MICROS);
    }

    @Test
    void shouldReleaseARetryableFailureBackToPendingWithABackedOffNextAttempt() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.retryableFailure("throttled"));
        when(pushDeliveryRepository.markForRetry(delivery, NOW_MICROS.plus(INITIAL_BACKOFF), "throttled"))
                .thenReturn(true);

        useCase.dispatchGroup(GROUP_ID);

        verify(pushDeliveryRepository).markForRetry(delivery, NOW_MICROS.plus(INITIAL_BACKOFF), "throttled");
        verify(pushDeliveryRepository, never()).markFailed(any(), anyString());
        verify(pushDeliveryRepository, never()).markSkipped(any(), anyString());
    }

    @Test
    void shouldSkipARetryableFailureWhenANewerPendingDeliveryOfTheItemAlreadyExistsForTheDevice() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.retryableFailure("throttled"));
        when(pushDeliveryRepository.markForRetry(eq(delivery), any(), eq("throttled"))).thenReturn(false);
        when(pushDeliveryRepository.markSkipped(eq(delivery), anyString())).thenReturn(true);

        useCase.dispatchGroup(GROUP_ID);

        verify(pushDeliveryRepository).markSkipped(delivery,
                "superseded by a newer pending delivery after a retryable failure: throttled");
        verify(pushDeliveryRepository, never()).markFailed(any(), anyString());
    }

    @Test
    void shouldMoveARetryableFailureToFailedOnceAttemptsAreExhausted() {
        var delivery = delivery(MAX_ATTEMPTS);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.retryableFailure("unavailable"));
        when(pushDeliveryRepository.markFailed(delivery, "unavailable")).thenReturn(true);

        useCase.dispatchGroup(GROUP_ID);

        verify(pushDeliveryRepository).markFailed(delivery, "unavailable");
        verify(pushDeliveryRepository, never()).markForRetry(any(), any(), anyString());
    }

    @Test
    void shouldFailTheDeliveryAndDeactivateTheDeviceOnAnInvalidToken() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.invalidToken("unregistered"));
        when(pushDeliveryRepository.markFailed(delivery, "unregistered")).thenReturn(true);

        useCase.dispatchGroup(GROUP_ID);

        verify(pushDeliveryRepository).markFailed(delivery, "unregistered");
        verify(userDeviceRepository).deactivate(DEVICE_ID);
    }

    @Test
    void shouldFailWithoutRetryOnAPermanentFailure() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.permanentFailure("payload rejected"));
        when(pushDeliveryRepository.markFailed(delivery, "payload rejected")).thenReturn(true);

        useCase.dispatchGroup(GROUP_ID);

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

        useCase.dispatchGroup(GROUP_ID);

        verify(pushDeliveryRepository).markSkipped(delivery, "push disabled");
    }

    @Test
    void shouldTreatAnExceptionFromTheSenderAsARetryableFailure() {
        var delivery = delivery(1);
        givenClaimed(delivery, PushDeliveryViewMother.postLike());
        when(pushNotificationSender.send(any())).thenThrow(new IllegalStateException("socket closed"));
        when(pushDeliveryRepository.markForRetry(eq(delivery), any(), anyString())).thenReturn(true);

        useCase.dispatchGroup(GROUP_ID);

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

        useCase.dispatchGroup(GROUP_ID);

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
    void shouldSkipAnItemWhoseActivityWasAllRemovedWithoutCallingTheSender() {
        assertSkippedWithoutSending(PushDeliveryViewMother.groupDeleted(), "inbox item deleted");
    }

    @Test
    void shouldSkipAnItemReadInTheAppAfterTheDeliveryWasScheduledWithoutCallingTheSender() {
        assertSkippedWithoutSending(PushDeliveryViewMother.readAt(PushDeliveryViewMother.FIRST_PENDING_AT
                .plusSeconds(5)), "inbox item read in the app");
    }

    @Test
    void shouldSendAnItemReadBeforeTheDeliveryWasScheduled() {
        givenClaimed(delivery(1), PushDeliveryViewMother.readAt(PushDeliveryViewMother.FIRST_PENDING_AT
                .minusSeconds(5)));
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.sent());

        useCase.dispatchGroup(GROUP_ID);

        verify(pushDeliveryRepository).markSent(DELIVERY_ID, NOW_MICROS);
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
    void shouldDispatchEveryDueDeliveryOfTheItemUntilNoneIsLeft() {
        var first = new PushDelivery(UUID.randomUUID(), GROUP_ID, DEVICE_ID, 1);
        var second = new PushDelivery(UUID.randomUUID(), GROUP_ID, DEVICE_ID, 1);
        when(pushDeliveryRepository.claimNextPending(GROUP_ID, NOW_MICROS))
                .thenReturn(Optional.of(first), Optional.of(second), Optional.empty());
        when(pushDeliveryRepository.findView(any())).thenReturn(Optional.of(PushDeliveryViewMother.postLike()));
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.sent());

        var dispatched = useCase.dispatchGroup(GROUP_ID);

        assertThat(dispatched).isEqualTo(2);
        verify(pushDeliveryRepository).markSent(first.id(), NOW_MICROS);
        verify(pushDeliveryRepository).markSent(second.id(), NOW_MICROS);
    }

    @Test
    void shouldClaimDueDeliveriesWithTheLeaseTimeoutAndStopAtTheBatchSize() {
        when(pushDeliveryRepository.claimNextDue(any(), any())).thenReturn(Optional.of(delivery(1)));
        when(pushDeliveryRepository.findView(DELIVERY_ID)).thenReturn(Optional.of(PushDeliveryViewMother.postLike()));
        when(pushNotificationSender.send(any())).thenReturn(PushSendResult.sent());

        var dispatched = useCase.dispatchDue();

        assertThat(dispatched).isEqualTo(10);
        verify(pushDeliveryRepository, times(10)).claimNextDue(NOW_MICROS, NOW_MICROS.minusSeconds(60));
    }

    @Test
    void shouldDoNothingWhenNothingIsDue() {
        when(pushDeliveryRepository.claimNextDue(any(), any())).thenReturn(Optional.empty());

        assertThat(useCase.dispatchDue()).isZero();
        verifyNoInteractions(pushNotificationSender);
    }

    private void assertSkippedWithoutSending(PushDeliveryView view, String reason) {
        var delivery = delivery(1);
        givenClaimed(delivery, view);
        when(pushDeliveryRepository.markSkipped(delivery, reason)).thenReturn(true);

        useCase.dispatchGroup(GROUP_ID);

        verify(pushDeliveryRepository).markSkipped(delivery, reason);
        verifyNoInteractions(pushNotificationSender);
        verify(pushDeliveryRepository, never()).markSent(any(), any());
    }

    private void givenClaimed(PushDelivery delivery, PushDeliveryView view) {
        when(pushDeliveryRepository.claimNextPending(GROUP_ID, NOW_MICROS))
                .thenReturn(Optional.of(delivery), Optional.empty());
        when(pushDeliveryRepository.findView(delivery.id())).thenReturn(Optional.of(view));
    }

    private PushMessage sentMessage() {
        var message = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushNotificationSender).send(message.capture());
        return message.getValue();
    }

    private static PushDelivery delivery(int attempts) {
        return new PushDelivery(DELIVERY_ID, GROUP_ID, DEVICE_ID, attempts);
    }
}
