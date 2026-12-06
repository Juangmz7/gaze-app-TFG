package com.app.notificationservice.push.infrastructure.fcm;

import java.util.List;

import lombok.extern.slf4j.Slf4j;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;

import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;
import com.app.notificationservice.push.application.port.PushMessage;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.application.port.PushSendResult;

/**
 * The push provider: Firebase Cloud Messaging through the Firebase Admin SDK, for Android and iOS (FCM's
 * APNs bridge). Device tokens must be FCM registration tokens. Never throws: every outcome, including an
 * unexpected exception, is a {@link PushSendResult}. Logs show the platform and the masked token only.
 */
@Slf4j
public final class FirebasePushNotificationSender implements PushNotificationSender {

    static final String EXPO_TOKEN_REASON = "expo push token, not an FCM registration token";
    private static final List<String> EXPO_TOKEN_PREFIXES = List.of("ExponentPushToken[", "ExpoPushToken[");

    private final FcmGateway fcmGateway;
    private final FcmMessageBuilder fcmMessageBuilder;
    private final FcmErrorMapper fcmErrorMapper;

    FirebasePushNotificationSender(FcmGateway fcmGateway, FcmMessageBuilder fcmMessageBuilder,
                                   FcmErrorMapper fcmErrorMapper) {
        this.fcmGateway = fcmGateway;
        this.fcmMessageBuilder = fcmMessageBuilder;
        this.fcmErrorMapper = fcmErrorMapper;
    }

    @Override
    public PushSendResult send(PushMessage message) {
        if (isExpoToken(message.token())) {
            log.warn("Not sending to {} device {}: Expo push tokens are not accepted, the app must register its FCM "
                    + "registration token", message.platform(), message.token().masked());
            return PushSendResult.invalidToken(EXPO_TOKEN_REASON);
        }
        try {
            var messageId = fcmGateway.send(fcmMessageBuilder.build(message));
            log.debug("FCM accepted the push to {} device {}: {}", message.platform(), message.token().masked(),
                    messageId);
            return PushSendResult.sent();
        } catch (FirebaseMessagingException exception) {
            return rejected(message, exception);
        } catch (RuntimeException exception) {
            log.warn("FCM adapter failed for {} device {}: {}", message.platform(), message.token().masked(),
                    exception.getClass().getSimpleName());
            return PushSendResult.retryableFailure(String.format("fcm adapter threw %s",
                    exception.getClass().getSimpleName()));
        }
    }

    private PushSendResult rejected(PushMessage message, FirebaseMessagingException exception) {
        var result = fcmErrorMapper.map(exception);
        if (exception.getMessagingErrorCode() == MessagingErrorCode.THIRD_PARTY_AUTH_ERROR) {
            log.error("FCM rejected the push to {} device {} with THIRD_PARTY_AUTH_ERROR: the APNs authentication "
                    + "key of the Firebase project is missing or wrong", message.platform(), message.token().masked());
        } else {
            log.debug("FCM rejected the push to {} device {}: {} ({})", message.platform(), message.token().masked(),
                    result.reason(), result.status());
        }
        return result;
    }

    private static boolean isExpoToken(DeviceToken token) {
        return EXPO_TOKEN_PREFIXES.stream().anyMatch(prefix -> token.value().startsWith(prefix));
    }
}
