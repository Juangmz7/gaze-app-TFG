package com.app.notificationservice.push.infrastructure.fcm;

import java.time.Clock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import com.app.notificationservice.push.application.port.PushNotificationSender;

/**
 * Builds the FCM sender when push is enabled. Asking for the (lazy) gateway initializes the FirebaseApp
 * and reads the credentials, so it only happens on that path, at startup.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FirebasePushNotificationSenderFactory {

    private final ObjectProvider<FcmGateway> fcmGateway;
    private final FcmProperties fcmProperties;

    public PushNotificationSender create() {
        var sender = new FirebasePushNotificationSender(
                fcmGateway.getObject(), new FcmMessageBuilder(Clock.systemUTC()), new FcmErrorMapper());
        log.info("Push enabled: sending through Firebase Cloud Messaging, project {}", fcmProperties.getProjectId());
        return sender;
    }
}
