package com.app.notificationservice.push.infrastructure.fcm;

import java.io.IOException;
import java.net.UnknownHostException;

import com.google.firebase.ErrorCode;
import com.google.firebase.messaging.MessagingErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.app.notificationservice.push.application.port.PushSendStatus;

import static org.assertj.core.api.Assertions.assertThat;

/** Real SDK exceptions (parsed from canned FCM answers, see {@link FirebaseMessagingExceptionMother}). */
class FcmErrorMapperTest {

    private final FcmErrorMapper mapper = new FcmErrorMapper();

    @ParameterizedTest
    @EnumSource(MessagingErrorCode.class)
    void shouldMapEveryMessagingErrorCode(MessagingErrorCode code) {
        var exception = FirebaseMessagingExceptionMother.of(code);

        var result = mapper.map(exception);

        assertThat(exception.getMessagingErrorCode()).isEqualTo(code);
        assertThat(result.status()).isEqualTo(expectedStatus(code));
        assertThat(result.reason()).isEqualTo(String.format("fcm %s", code));
    }

    @Test
    void shouldTreatTheLegacyApnsAuthErrorAsAPermanentThirdPartyAuthError() {
        var result = mapper.map(FirebaseMessagingExceptionMother.apnsAuthError());

        assertThat(result.status()).isEqualTo(PushSendStatus.PERMANENT_FAILURE);
        assertThat(result.reason()).isEqualTo("fcm THIRD_PARTY_AUTH_ERROR");
    }

    @Test
    void shouldRetryATimeout() {
        var exception = FirebaseMessagingExceptionMother.timeout();

        var result = mapper.map(exception);

        assertThat(exception.getMessagingErrorCode()).isNull();
        assertThat(result.status()).isEqualTo(PushSendStatus.RETRYABLE_FAILURE);
        assertThat(result.reason()).startsWith(FcmErrorMapper.IO_REASON_PREFIX);
    }

    @Test
    void shouldRetryAnyIoError() {
        var unknownHost = mapper.map(FirebaseMessagingExceptionMother.ioError(new UnknownHostException("fcm")));
        var reset = mapper.map(FirebaseMessagingExceptionMother.ioError(new IOException("Connection reset")));

        assertThat(unknownHost.status()).isEqualTo(PushSendStatus.RETRYABLE_FAILURE);
        assertThat(unknownHost.reason()).isEqualTo(String.format("fcm I/O error %s", ErrorCode.UNAVAILABLE));
        assertThat(reset.status()).isEqualTo(PushSendStatus.RETRYABLE_FAILURE);
        assertThat(reset.reason()).isEqualTo(String.format("fcm I/O error %s", ErrorCode.UNKNOWN));
    }

    @Test
    void shouldRetryAnErrorWithoutFcmDetailUsingItsCodeAsTheReason() {
        var exception = FirebaseMessagingExceptionMother.withoutDetail(500);

        var result = mapper.map(exception);

        assertThat(exception.getMessagingErrorCode()).isNull();
        assertThat(result.status()).isEqualTo(PushSendStatus.RETRYABLE_FAILURE);
        assertThat(result.reason()).isEqualTo(String.format("fcm %s (HTTP 500)", ErrorCode.INTERNAL));
    }

    @Test
    void shouldNeverCopyTheProviderMessageIntoTheReason() {
        var exception = FirebaseMessagingExceptionMother.ioError(new IOException("token-for-a-canned-error"));

        var result = mapper.map(exception);

        assertThat(result.reason()).doesNotContain("token-for-a-canned-error").doesNotContain("Request failed");
    }

    private static PushSendStatus expectedStatus(MessagingErrorCode code) {
        return switch (code) {
            case UNREGISTERED, SENDER_ID_MISMATCH -> PushSendStatus.INVALID_TOKEN;
            case INVALID_ARGUMENT, THIRD_PARTY_AUTH_ERROR -> PushSendStatus.PERMANENT_FAILURE;
            case UNAVAILABLE, INTERNAL, QUOTA_EXCEEDED -> PushSendStatus.RETRYABLE_FAILURE;
        };
    }
}
