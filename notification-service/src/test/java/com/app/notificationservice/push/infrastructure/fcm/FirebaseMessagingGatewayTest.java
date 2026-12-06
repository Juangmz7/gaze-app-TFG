package com.app.notificationservice.push.infrastructure.fcm;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import org.junit.jupiter.api.Test;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.push.application.port.PushMessage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The real gateway and Firebase Admin SDK against {@link MockFcmBackend}: no network, no key file. */
class FirebaseMessagingGatewayTest {

    @Test
    void shouldPostTheMessageToTheProjectsSendEndpointAndReturnTheMessageId() throws Exception {
        var backend = new MockFcmBackend();
        var token = DeviceTokenMother.fcmToken();
        var message = new FcmMessageBuilder(Clock.systemUTC()).build(new PushMessage(new DeviceToken(token),
                DevicePlatform.IOS, "New like", "alice liked your post", 2, "post:1", Map.of("type", "POST_LIKE"),
                Duration.ofHours(1)));

        String messageId;
        try (var gateway = backend.gateway()) {
            messageId = gateway.send(message);
        }

        assertThat(messageId).isEqualTo(MockFcmBackend.MESSAGE_ID);
        assertThat(backend.requests()).singleElement().satisfies(request -> {
            assertThat(request.method()).isEqualTo("POST");
            assertThat(request.url()).isEqualTo(MockFcmBackend.SEND_URL);
            assertThat(request.authorization()).isEqualTo(String.format("Bearer %s", MockFcmBackend.ACCESS_TOKEN));
            var body = FcmMessageJson.readTree(request.body());
            assertThat(body.path("message")).isEqualTo(FcmMessageJson.toJson(message));
            assertThat(body.path("message").path("android").path("collapse_key").asString()).isEqualTo("post:1");
        });
    }

    @Test
    void shouldApplyTheConfiguredTimeoutsToTheFcmRequest() throws Exception {
        var backend = new MockFcmBackend();
        var properties = new FcmProperties();
        properties.setProjectId(MockFcmBackend.PROJECT_ID);
        properties.setConnectTimeout(Duration.ofMillis(1234));
        properties.setReadTimeout(Duration.ofMillis(5678));

        try (var gateway = backend.gateway(properties)) {
            gateway.send(Message.builder().setToken(DeviceTokenMother.fcmToken()).build());
        }

        assertThat(backend.requests()).singleElement().satisfies(request -> {
            assertThat(request.connectTimeout()).isEqualTo(1234);
            assertThat(request.readTimeout()).isEqualTo(5678);
            assertThat(request.writeTimeout()).isEqualTo(5678);
        });
    }

    @Test
    void shouldSurfaceTheFcmErrorCodeOfARejectedMessage() {
        var backend = new MockFcmBackend().failWith(404, "UNREGISTERED");

        try (var gateway = backend.gateway()) {
            assertThatThrownBy(() -> gateway.send(Message.builder().setToken(DeviceTokenMother.fcmToken()).build()))
                    .isInstanceOfSatisfying(FirebaseMessagingException.class, exception ->
                            assertThat(exception.getMessagingErrorCode()).isEqualTo(MessagingErrorCode.UNREGISTERED));
        }
    }

    @Test
    void shouldUseItsOwnFirebaseAppAndDeleteItOnClose() {
        var first = new MockFcmBackend().gateway();
        var second = new MockFcmBackend().gateway();

        assertThat(first.appName()).startsWith(FirebaseMessagingGateway.APP_NAME_PREFIX).isNotEqualTo(second.appName());
        first.close();
        second.close();

        assertThat(FirebaseApp.getApps()).extracting(FirebaseApp::getName)
                .doesNotContain(first.appName(), second.appName());
    }
}
