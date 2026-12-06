package com.app.notificationservice.device.infrastructure.dto;

import jakarta.validation.constraints.NotNull;

/** The token has no Bean Validation: {@code DeviceToken} checks it and answers 400 invalid_device_token. */
public record RegisterDeviceRequest(
        String token,
        @NotNull(message = "platform must not be null")
        DevicePlatformRequest platform
) {
}
