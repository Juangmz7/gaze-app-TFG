package com.app.notificationservice.push.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.notification.domain.enums.NotificationType;
import com.app.notificationservice.push.application.dto.PushGroupStatus;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;
import com.app.notificationservice.push.domain.model.PushGroupingPolicy;
import com.app.notificationservice.push.domain.model.PushSchedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnqueuePushDeliveriesUseCaseTest {

    private static final UUID GROUP_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00.123456789Z");
    private static final Instant NOW_MICROS = Instant.parse("2026-12-03T10:00:00.123456Z");
    private static final Duration QUIET_PERIOD = Duration.ofSeconds(30);
    private static final Duration MAX_WAIT = Duration.ofMinutes(2);
    private static final Duration COOLDOWN = Duration.ofMinutes(1);

    @Mock
    private PushDeliveryRepository pushDeliveryRepository;

    private EnqueuePushDeliveriesUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new EnqueuePushDeliveriesUseCase(pushDeliveryRepository,
                new PushGroupingPolicy(QUIET_PERIOD, MAX_WAIT, COOLDOWN), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldScheduleTheFirstActivityOfAnItemAtOnceForEveryActiveDevice() {
        when(pushDeliveryRepository.findGroupStatus(GROUP_ID))
                .thenReturn(Optional.of(new PushGroupStatus(NotificationType.POST_LIKE, null, false, null)));
        when(pushDeliveryRepository.scheduleForActiveDevices(GROUP_ID, PushSchedule.now(NOW_MICROS), NOW_MICROS))
                .thenReturn(2);

        assertThat(useCase.enqueue(GROUP_ID)).isEqualTo(2);
    }

    @Test
    void shouldCoalesceActivityOfAnItemWithAPendingPushIntoTheTrailingOne() {
        var pendingSince = NOW_MICROS.minusSeconds(20);
        when(pushDeliveryRepository.findGroupStatus(GROUP_ID)).thenReturn(Optional.of(
                new PushGroupStatus(NotificationType.POST_COMMENT, null, false, pendingSince)));

        useCase.enqueue(GROUP_ID);

        verify(pushDeliveryRepository).scheduleForActiveDevices(GROUP_ID,
                PushSchedule.trailing(pendingSince, NOW_MICROS.plus(QUIET_PERIOD)), NOW_MICROS);
    }

    @Test
    void shouldPushNeverGroupedCollabTypesAtOnceEvenWithinTheCooldown() {
        when(pushDeliveryRepository.findGroupStatus(GROUP_ID)).thenReturn(Optional.of(
                new PushGroupStatus(NotificationType.COLLAB_REQUEST, NOW_MICROS.minusSeconds(1), true, null)));

        useCase.enqueue(GROUP_ID);

        verify(pushDeliveryRepository).scheduleForActiveDevices(GROUP_ID, PushSchedule.now(NOW_MICROS), NOW_MICROS);
    }

    @Test
    void shouldScheduleNothingWhenTheItemDoesNotExist() {
        when(pushDeliveryRepository.findGroupStatus(GROUP_ID)).thenReturn(Optional.empty());

        assertThat(useCase.enqueue(GROUP_ID)).isZero();
        verify(pushDeliveryRepository, never()).scheduleForActiveDevices(any(), any(), any());
    }
}
