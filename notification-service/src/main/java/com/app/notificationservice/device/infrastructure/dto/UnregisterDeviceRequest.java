package com.app.notificationservice.device.infrastructure.dto;

/** The token has no Bean Validation: {@code DeviceToken} checks it and answers 400 invalid_device_token. */
public record UnregisterDeviceRequest(String token) {
}
