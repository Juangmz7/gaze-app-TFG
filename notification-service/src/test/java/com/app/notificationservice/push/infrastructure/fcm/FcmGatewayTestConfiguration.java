package com.app.notificationservice.push.infrastructure.fcm;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Replaces only the FCM gateway, so the real {@link FirebasePushNotificationSender} (builder, error mapping)
 * runs with push enabled while the real, lazy gateway is never created (no FirebaseApp, no credentials).
 */
@TestConfiguration(proxyBeanMethods = false)
class FcmGatewayTestConfiguration {

    @Bean
    @Primary
    RecordingFcmGateway recordingFcmGateway() {
        return new RecordingFcmGateway();
    }
}
