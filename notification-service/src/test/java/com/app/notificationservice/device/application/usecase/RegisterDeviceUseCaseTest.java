package com.app.notificationservice.device.application.usecase;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.app.notificationservice.device.application.commands.RegisterDeviceCommand;
import com.app.notificationservice.device.application.repository.UserDeviceRepository;
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.domain.exception.InvalidDeviceTokenException;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;
import com.app.notificationservice.device.testutil.DeviceTokenMother;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegisterDeviceUseCaseTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private UserDeviceRepository userDeviceRepository;

    @InjectMocks
    private RegisterDeviceUseCase registerDeviceUseCase;

    @Test
    void shouldUpsertTheTokenForTheCallerAndReturnTheDeviceId() {
        var token = DeviceTokenMother.token();
        var deviceId = UUID.randomUUID();
        when(userDeviceRepository.register(USER_ID, new DeviceToken(token), DevicePlatform.ANDROID))
                .thenReturn(deviceId);

        var registered = registerDeviceUseCase.register(
                new RegisterDeviceCommand(USER_ID, token, DevicePlatform.ANDROID));

        assertThat(registered).isEqualTo(deviceId);
    }

    @Test
    void shouldRejectAnInvalidTokenWithoutTouchingTheRepository() {
        var command = new RegisterDeviceCommand(USER_ID, DeviceTokenMother.tokenWithWhitespace(), DevicePlatform.IOS);

        assertThatThrownBy(() -> registerDeviceUseCase.register(command))
                .isInstanceOf(InvalidDeviceTokenException.class);
        verifyNoInteractions(userDeviceRepository);
    }
}
