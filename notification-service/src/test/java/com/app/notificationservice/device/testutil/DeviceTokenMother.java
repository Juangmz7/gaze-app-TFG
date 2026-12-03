package com.app.notificationservice.device.testutil;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;

/** Device tokens shaped like a provider's (unique per call: Expo by default, FCM), and invalid variants. */
public final class DeviceTokenMother {

    private static final SecureRandom RANDOM = new SecureRandom();

    private DeviceTokenMother() {
    }

    /** Shaped like an FCM registration token: {@code <instance id>:APA91b<payload>}, about 160 characters. */
    public static String fcmToken() {
        return String.format("%s:APA91b%s", randomUrlSafe(16), randomUrlSafe(100));
    }

    private static String randomUrlSafe(int bytes) {
        var value = new byte[bytes];
        RANDOM.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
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
