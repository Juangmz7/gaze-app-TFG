package com.app.notificationservice.device.application.usecase;

import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.device.application.commands.RegisterDeviceCommand;
import com.app.notificationservice.device.application.repository.UserDeviceRepository;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;

@Slf4j
@Service
@RequiredArgsConstructor
public class RegisterDeviceUseCase {

    private final UserDeviceRepository userDeviceRepository;

    @Transactional
    public UUID register(RegisterDeviceCommand command) {
        var token = new DeviceToken(command.token());

        var deviceId = userDeviceRepository.register(command.userId(), token, command.platform());

        log.info("Registered {} device {} (token {}) for user {}",
                command.platform(), deviceId, token.masked(), command.userId());
        return deviceId;
    }
}
