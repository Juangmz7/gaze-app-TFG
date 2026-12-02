package com.app.notificationservice.push.infrastructure.fcm;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Objects;

import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.AndroidNotification;
import com.google.firebase.messaging.ApnsConfig;
import com.google.firebase.messaging.Aps;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.Notification;

import com.app.notificationservice.push.application.port.PushMessage;

/**
 * {@link PushMessage} to FCM v1 message. The collapse key is used three ways: Android {@code tag} (replaces
 * the previous notification of the same key in the tray), Android {@code collapse_key} (only collapses
 * messages queued while the device is offline) and APNs {@code thread-id} / {@code apns-collapse-id}.
 */
final class FcmMessageBuilder {

    static final String DEFAULT_SOUND = "default";
    static final String APNS_EXPIRATION_HEADER = "apns-expiration";
    static final String APNS_COLLAPSE_ID_HEADER = "apns-collapse-id";
    /** APNs rejects a longer apns-collapse-id. */
    static final int APNS_COLLAPSE_ID_MAX_BYTES = 64;

    private final Clock clock;

    FcmMessageBuilder(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    Message build(PushMessage push) {
        Objects.requireNonNull(push, "push message must not be null");
        return Message.builder()
                .setToken(push.token().value())
                .setNotification(Notification.builder()
                        .setTitle(push.title())
                        .setBody(push.body())
                        .build())
                .putAllData(push.data())
                .setAndroidConfig(android(push))
                .setApnsConfig(apns(push))
                .build();
    }

    private static AndroidConfig android(PushMessage push) {
        return AndroidConfig.builder()
                .setTtl(push.timeToLive().toMillis())
                .setCollapseKey(push.collapseKey())
                .setPriority(AndroidConfig.Priority.HIGH)
                .setNotification(AndroidNotification.builder()
                        .setTag(push.collapseKey())
                        .build())
                .build();
    }

    private ApnsConfig apns(PushMessage push) {
        var expiresAt = clock.instant().plus(push.timeToLive()).getEpochSecond();
        var apns = ApnsConfig.builder()
                .setAps(Aps.builder()
                        .setBadge(push.badge())
                        .setThreadId(push.collapseKey())
                        .setSound(DEFAULT_SOUND)
                        .build())
                .putHeader(APNS_EXPIRATION_HEADER, Long.toString(expiresAt));
        if (fitsApnsCollapseId(push.collapseKey())) {
            apns.putHeader(APNS_COLLAPSE_ID_HEADER, push.collapseKey());
        }
        return apns.build();
    }

    private static boolean fitsApnsCollapseId(String collapseKey) {
        return collapseKey.getBytes(StandardCharsets.UTF_8).length <= APNS_COLLAPSE_ID_MAX_BYTES;
    }
}
