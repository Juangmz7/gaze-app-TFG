package com.app.notificationservice.push.infrastructure.disabled;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;
import com.app.notificationservice.push.application.port.PushMessage;
import com.app.notificationservice.push.application.port.PushSendStatus;

import static org.assertj.core.api.Assertions.assertThat;

class DisabledPushNotificationSenderTest {

    @Test
    void shouldSendNothingAndReportTheDeliveryAsSkipped() {
        var message = new PushMessage(new DeviceToken("ExponentPushToken[abc]"), DevicePlatform.ANDROID, "New like",
                "alice liked your post", 1, "post:1", Map.of(), Duration.ofHours(1));

        var result = new DisabledPushNotificationSender().send(message);

        assertThat(result.status()).isEqualTo(PushSendStatus.SKIPPED);
        assertThat(result.reason()).isEqualTo(DisabledPushNotificationSender.REASON);
    }
}
