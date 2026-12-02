package com.app.notificationservice.device.application.usecase;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.device.application.commands.UnregisterDeviceCommand;
import com.app.notificationservice.device.application.repository.UserDeviceRepository;
import com.app.notificationservice.device.domain.exception.InvalidDeviceTokenException;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;
import com.app.notificationservice.device.testutil.DeviceTokenMother;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UnregisterDeviceUseCaseTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private UserDeviceRepository userDeviceRepository;

    @InjectMocks
    private UnregisterDeviceUseCase unregisterDeviceUseCase;

    @Test
    void shouldDeleteOnlyTheCallersDeviceWithThatToken() {
        var token = DeviceTokenMother.token();
        when(userDeviceRepository.unregister(USER_ID, new DeviceToken(token))).thenReturn(true);

        unregisterDeviceUseCase.unregister(new UnregisterDeviceCommand(USER_ID, token));

        verify(userDeviceRepository).unregister(USER_ID, new DeviceToken(token));
    }

    @Test
    void shouldSucceedWhenTheCallerHasNoDeviceWithThatToken() {
        var token = DeviceTokenMother.token();
        when(userDeviceRepository.unregister(USER_ID, new DeviceToken(token))).thenReturn(false);

        assertThatNoException().isThrownBy(
                () -> unregisterDeviceUseCase.unregister(new UnregisterDeviceCommand(USER_ID, token)));
    }

    @Test
    void shouldRejectAnInvalidTokenWithoutTouchingTheRepository() {
        assertThatThrownBy(() -> unregisterDeviceUseCase.unregister(new UnregisterDeviceCommand(USER_ID, " ")))
                .isInstanceOf(InvalidDeviceTokenException.class);
        verifyNoInteractions(userDeviceRepository);
    }
}
