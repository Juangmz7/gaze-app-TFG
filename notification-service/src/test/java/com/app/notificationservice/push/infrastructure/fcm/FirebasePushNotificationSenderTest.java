package com.app.notificationservice.push.infrastructure.fcm;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.google.firebase.messaging.MessagingErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.domain.model.valueobj.DeviceToken;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.push.application.port.PushMessage;
import com.app.notificationservice.push.application.port.PushSendResult;
import com.app.notificationservice.push.application.port.PushSendStatus;

import static org.assertj.core.api.Assertions.assertThat;

class FirebasePushNotificationSenderTest {

    private final RecordingFcmGateway gateway = new RecordingFcmGateway();
    private final FirebasePushNotificationSender sender = new FirebasePushNotificationSender(
            gateway, new FcmMessageBuilder(Clock.systemUTC()), new FcmErrorMapper());
    private final Logger logger = (Logger) LoggerFactory.getLogger(FirebasePushNotificationSender.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private Level previousLevel;

    @BeforeEach
    void captureLogs() {
        previousLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        logger.detachAppender(logs);
        logger.setLevel(previousLevel);
    }

    @Test
    void shouldReportSentWhenFcmReturnsAMessageId() {
        var token = DeviceTokenMother.fcmToken();

        var result = sender.send(push(token));

        assertThat(result).isEqualTo(PushSendResult.sent());
        assertThat(gateway.sent()).singleElement().satisfies(sent ->
                assertThat(FcmMessageJson.toJson(sent.message()).path("token").asString()).isEqualTo(token));
    }

    @Test
    void shouldReportAnInvalidTokenWhenFcmSaysTheTokenIsDead() {
        gateway.failWith(FirebaseMessagingExceptionMother.of(MessagingErrorCode.UNREGISTERED));

        var result = sender.send(push(DeviceTokenMother.fcmToken()));

        assertThat(result.status()).isEqualTo(PushSendStatus.INVALID_TOKEN);
        assertThat(result.reason()).isEqualTo("fcm UNREGISTERED");
    }

    @Test
    void shouldReportAPermanentFailureAndLogAnErrorWhenTheApnsKeyIsWrong() {
        gateway.failWith(FirebaseMessagingExceptionMother.of(MessagingErrorCode.THIRD_PARTY_AUTH_ERROR));

        var result = sender.send(push(DeviceTokenMother.fcmToken()));

        assertThat(result.status()).isEqualTo(PushSendStatus.PERMANENT_FAILURE);
        assertThat(logs.list).filteredOn(event -> event.getLevel() == Level.ERROR).singleElement()
                .satisfies(event -> assertThat(event.getFormattedMessage()).contains("APNs authentication key"));
    }

    @Test
    void shouldReportARetryableFailureWhenTheCallTimesOut() {
        gateway.failWith(FirebaseMessagingExceptionMother.timeout());

        var result = sender.send(push(DeviceTokenMother.fcmToken()));

        assertThat(result.status()).isEqualTo(PushSendStatus.RETRYABLE_FAILURE);
    }

    @Test
    void shouldNeverThrowAndTurnAnUnexpectedExceptionIntoAShortRetryableReason() {
        var token = DeviceTokenMother.fcmToken();
        gateway.throwFor(token, new IllegalStateException(String.format("boom for %s", token)));

        var result = sender.send(push(token));

        assertThat(result.status()).isEqualTo(PushSendStatus.RETRYABLE_FAILURE);
        assertThat(result.reason()).isEqualTo("fcm adapter threw IllegalStateException");
    }

    @Test
    void shouldRejectAnExpoPushTokenWithoutCallingFcm() {
        var result = sender.send(push(DeviceTokenMother.token()));

        assertThat(result.status()).isEqualTo(PushSendStatus.INVALID_TOKEN);
        assertThat(result.reason()).isEqualTo(FirebasePushNotificationSender.EXPO_TOKEN_REASON);
        assertThat(gateway.sent()).isEmpty();
    }

    @Test
    void shouldNeverLogTheFullDeviceToken() {
        var sentToken = DeviceTokenMother.fcmToken();
        var deadToken = DeviceTokenMother.fcmToken();
        var apnsToken = DeviceTokenMother.fcmToken();
        var timeoutToken = DeviceTokenMother.fcmToken();
        var crashingToken = DeviceTokenMother.fcmToken();
        var expoToken = DeviceTokenMother.token();
        gateway.failWith(deadToken, FirebaseMessagingExceptionMother.of(MessagingErrorCode.UNREGISTERED));
        gateway.failWith(apnsToken, FirebaseMessagingExceptionMother.of(MessagingErrorCode.THIRD_PARTY_AUTH_ERROR));
        gateway.failWith(timeoutToken, FirebaseMessagingExceptionMother.timeout());
        gateway.throwFor(crashingToken, new IllegalStateException(String.format("token %s", crashingToken)));
        var tokens = new String[] {sentToken, deadToken, apnsToken, timeoutToken, crashingToken, expoToken};

        for (var token : tokens) {
            sender.send(push(token));
        }

        assertThat(logs.list).hasSizeGreaterThanOrEqualTo(tokens.length).allSatisfy(event -> {
            assertThat(event.getThrowableProxy()).as("no exception (and its message) is logged").isNull();
            assertThat(event.getFormattedMessage()).as("the masked token only").contains("device ...");
            for (var token : tokens) {
                assertThat(event.getFormattedMessage()).doesNotContain(token);
            }
        });
    }

    private static PushMessage push(String token) {
        return new PushMessage(new DeviceToken(token), DevicePlatform.ANDROID, "New like", "alice liked your post", 1,
                "post:1", Map.of("type", "POST_LIKE"), Duration.ofHours(1));
    }
}
