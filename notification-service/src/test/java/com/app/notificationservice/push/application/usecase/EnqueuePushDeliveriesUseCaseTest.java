package com.app.notificationservice.push.application.usecase;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.push.application.repository.PushDeliveryRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnqueuePushDeliveriesUseCaseTest {

    @Mock
    private PushDeliveryRepository pushDeliveryRepository;

    @InjectMocks
    private EnqueuePushDeliveriesUseCase enqueuePushDeliveriesUseCase;

    @Test
    void shouldEnqueueOneDeliveryPerActiveDeviceOfTheRecipient() {
        var notificationId = UUID.randomUUID();
        when(pushDeliveryRepository.enqueueForActiveDevices(notificationId)).thenReturn(2);

        assertThat(enqueuePushDeliveriesUseCase.enqueue(notificationId)).isEqualTo(2);
    }
}
