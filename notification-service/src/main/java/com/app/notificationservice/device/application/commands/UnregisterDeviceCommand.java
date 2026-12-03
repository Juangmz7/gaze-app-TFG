package com.app.notificationservice.device.application.commands;

import java.util.UUID;

/** The token is checked by the use case through {@code DeviceToken}. */
public record UnregisterDeviceCommand(UUID userId, String token) {
}
