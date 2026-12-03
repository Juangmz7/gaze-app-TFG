package com.app.notificationservice.device.infrastructure.repository;

import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.app.notificationservice.device.application.repository.UserDeviceRepository;
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;

@Repository
@RequiredArgsConstructor
public class UserDeviceRepositoryImpl implements UserDeviceRepository {

    private final UserDeviceJpaRepository userDeviceJpaRepository;

    @Override
    public UUID register(UUID userId, DeviceToken token, DevicePlatform platform) {
        return userDeviceJpaRepository.register(UUID.randomUUID(), userId, token.value(), platform.name());
    }

    @Override
    public boolean unregister(UUID userId, DeviceToken token) {
        return userDeviceJpaRepository.deleteByTokenAndUserId(token.value(), userId) > 0;
    }

    @Override
    public boolean deactivate(UUID deviceId) {
        return userDeviceJpaRepository.deactivateIfActive(deviceId) > 0;
    }
}
