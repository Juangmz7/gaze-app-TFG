package com.app.notificationservice.push.infrastructure.fcm;

import java.util.UUID;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;

/**
 * Owns the push FirebaseApp. Each instance gets its own app name (never {@code [DEFAULT]}), so a refreshed
 * context or several cached test contexts never fail with "FirebaseApp name ... already exists"; the app
 * is deleted when the Spring context closes the bean.
 */
final class FirebaseMessagingGateway implements FcmGateway, AutoCloseable {

    static final String APP_NAME_PREFIX = "notification-service-push-";

    private final FirebaseApp app;
    private final FirebaseMessaging messaging;

    FirebaseMessagingGateway(FirebaseOptions options) {
        this.app = FirebaseApp.initializeApp(options, String.format("%s%s", APP_NAME_PREFIX, UUID.randomUUID()));
        this.messaging = FirebaseMessaging.getInstance(app);
    }

    @Override
    public String send(Message message) throws FirebaseMessagingException {
        return messaging.send(message);
    }

    String appName() {
        return app.getName();
    }

    @Override
    public void close() {
        app.delete();
    }
}
