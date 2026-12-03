package com.app.notificationservice.device.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app.notificationservice.device.application.commands.UnregisterDeviceCommand;
import com.app.notificationservice.device.application.repository.UserDeviceRepository;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;

@Slf4j
@Service
@RequiredArgsConstructor
public class UnregisterDeviceUseCase {

    private final UserDeviceRepository userDeviceRepository;

    @Transactional
    public void unregister(UnregisterDeviceCommand command) {
        var token = new DeviceToken(command.token());

        var removed = userDeviceRepository.unregister(command.userId(), token);

        log.info("Unregister of device token {} for user {}: {}",
                token.masked(), command.userId(), removed ? "removed" : "no device of this user");
    }
}
