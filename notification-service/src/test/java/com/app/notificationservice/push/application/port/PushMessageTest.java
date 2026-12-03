package com.app.notificationservice.push.application.port;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PushMessageTest {

    private static final DeviceToken TOKEN = new DeviceToken("ExponentPushToken[verysecret654321]");

    @Test
    void shouldNeverPrintTheFullTokenOrTheTexts() {
        var message = new PushMessage(TOKEN, DevicePlatform.IOS, "New like", "alice liked your post", 2,
                "post:1", Map.of("type", "POST_LIKE"), Duration.ofHours(1));

        assertThat(message.toString()).contains("...54321]").doesNotContain("verysecret", "alice liked your post");
    }

    @Test
    void shouldCopyTheDataMap() {
        var data = new HashMap<String, String>();
        data.put("type", "FOLLOW");
        var message = new PushMessage(TOKEN, DevicePlatform.ANDROID, "t", "b", 0, "user:1", data, Duration.ofHours(1));

        data.put("extra", "value");

        assertThat(message.data()).containsOnlyKeys("type");
    }

    @Test
    void shouldRejectMissingFieldsANegativeBadgeAndANonPositiveTimeToLive() {
        assertThatThrownBy(() -> new PushMessage(null, DevicePlatform.IOS, "t", "b", 0, "k", Map.of(),
                Duration.ofHours(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PushMessage(TOKEN, DevicePlatform.IOS, "t", "b", -1, "k", Map.of(),
                Duration.ofHours(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PushMessage(TOKEN, DevicePlatform.IOS, "t", "b", 0, "k", Map.of(),
                Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }
}
