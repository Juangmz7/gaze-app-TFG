package com.app.notificationservice.device.application.commands;

import java.util.UUID;

import com.app.notificationservice.device.domain.enums.DevicePlatform;

/** The token is checked by the use case through {@code DeviceToken}. */
public record RegisterDeviceCommand(UUID userId, String token, DevicePlatform platform) {
}
