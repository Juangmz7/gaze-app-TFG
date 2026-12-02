package com.app.notificationservice.device.infrastructure.dto;

import com.app.notificationservice.device.domain.enums.DevicePlatform;

public enum DevicePlatformRequest {
    IOS,
    ANDROID;

    public DevicePlatform toDomain() {
        return switch (this) {
            case IOS -> DevicePlatform.IOS;
            case ANDROID -> DevicePlatform.ANDROID;
        };
    }
}
