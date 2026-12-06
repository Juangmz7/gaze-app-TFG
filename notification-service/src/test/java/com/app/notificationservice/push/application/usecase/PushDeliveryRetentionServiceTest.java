package com.app.notificationservice.push.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.push.application.policy.PushRetentionPolicy;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PushDeliveryRetentionServiceTest {

    private static final int BATCH_SIZE = 100;
    private static final int MAX_BATCHES = 3;
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Mock
    private PushDeliveryRepository pushDeliveryRepository;

    private PushDeliveryRetentionService service;

    @BeforeEach
    void setUp() {
        service = new PushDeliveryRetentionService(pushDeliveryRepository,
                new PushRetentionPolicy(Duration.ofDays(7), BATCH_SIZE, MAX_BATCHES), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldDeleteFinishedDeliveriesOlderThanThePeriodUntilABatchIsNotFull() {
        when(pushDeliveryRepository.deleteFinishedBefore(any(), eq(BATCH_SIZE))).thenReturn(BATCH_SIZE, 40);

        service.run();

        var createdBefore = ArgumentCaptor.forClass(Instant.class);
        verify(pushDeliveryRepository, times(2)).deleteFinishedBefore(createdBefore.capture(), eq(BATCH_SIZE));
        assertThat(createdBefore.getAllValues()).containsOnly(NOW.minus(Duration.ofDays(7)));
    }

    @Test
    void shouldStopAfterTheMaxBatchesPerRun() {
        when(pushDeliveryRepository.deleteFinishedBefore(any(), eq(BATCH_SIZE))).thenReturn(BATCH_SIZE);

        service.run();

        verify(pushDeliveryRepository, times(MAX_BATCHES)).deleteFinishedBefore(any(), eq(BATCH_SIZE));
    }
}
