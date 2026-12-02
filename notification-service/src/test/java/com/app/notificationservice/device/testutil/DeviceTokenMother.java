package com.app.notificationservice.device.testutil;

import java.util.UUID;

import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;

/** Device tokens shaped like a provider's (unique per call), and invalid variants. */
public final class DeviceTokenMother {

    private DeviceTokenMother() {
    }

    public static String token() {
        return String.format("ExponentPushToken[%s]", UUID.randomUUID().toString().replace("-", ""));
    }

    public static String maxLengthToken() {
        return "a".repeat(DeviceToken.MAX_LENGTH);
    }

    public static String oversizedToken() {
        return "a".repeat(DeviceToken.MAX_LENGTH + 1);
    }

    public static String tokenWithWhitespace() {
        return "ExponentPushToken[abc def]";
    }
}
