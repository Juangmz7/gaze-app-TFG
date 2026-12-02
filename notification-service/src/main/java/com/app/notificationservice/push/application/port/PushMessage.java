package com.app.notificationservice.push.application.port;

import java.time.Duration;
import java.util.Map;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;

/**
 * One rendered push for one device, with no provider types. {@code collapseKey} groups the pushes about
 * the same target on the device (thread / tag); {@code data} carries the deep-link ids. {@link #toString()}
 * never shows the full token.
 */
public record PushMessage(
        DeviceToken token,
        DevicePlatform platform,
        String title,
        String body,
        int badge,
        String collapseKey,
        Map<String, String> data,
        Duration timeToLive
) {

    public PushMessage {
        if (token == null || platform == null || title == null || body == null || collapseKey == null
                || data == null || timeToLive == null) {
            throw new IllegalArgumentException("Push message fields must not be null");
        }
        if (badge < 0) {
            throw new IllegalArgumentException("Push badge must not be negative");
        }
        if (timeToLive.isNegative() || timeToLive.isZero()) {
            throw new IllegalArgumentException("Push time-to-live must be positive");
        }
        data = Map.copyOf(data);
    }

    @Override
    public String toString() {
        return String.format("PushMessage[token=%s, platform=%s, badge=%d, collapseKey=%s, data=%s, timeToLive=%s]",
                token.masked(), platform, badge, collapseKey, data, timeToLive);
    }
}
