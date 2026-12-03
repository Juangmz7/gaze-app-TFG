package com.app.notificationservice.push.infrastructure.fcm;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.Map;

import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;

/**
 * Real {@link FirebaseMessagingException}s (their constructors are not public), produced by the SDK itself
 * parsing a canned FCM answer from {@link MockFcmBackend}: what the adapter receives in production.
 */
final class FirebaseMessagingExceptionMother {

    /** The FCM v1 errorCode and the HTTP status FCM answers it with (UNAVAILABLE: 500, since the SDK retries 503). */
    private static final Map<MessagingErrorCode, Wire> WIRE = Map.of(
            MessagingErrorCode.UNREGISTERED, new Wire(404, "UNREGISTERED"),
            MessagingErrorCode.SENDER_ID_MISMATCH, new Wire(403, "SENDER_ID_MISMATCH"),
            MessagingErrorCode.INVALID_ARGUMENT, new Wire(400, "INVALID_ARGUMENT"),
            MessagingErrorCode.THIRD_PARTY_AUTH_ERROR, new Wire(401, "THIRD_PARTY_AUTH_ERROR"),
            MessagingErrorCode.QUOTA_EXCEEDED, new Wire(429, "QUOTA_EXCEEDED"),
            MessagingErrorCode.UNAVAILABLE, new Wire(500, "UNAVAILABLE"),
            MessagingErrorCode.INTERNAL, new Wire(500, "INTERNAL")
    );

    private FirebaseMessagingExceptionMother() {
    }

    static FirebaseMessagingException of(MessagingErrorCode code) {
        var wire = WIRE.get(code);
        if (wire == null) {
            throw new IllegalArgumentException(String.format("No canned FCM answer for %s", code));
        }
        return capture(new MockFcmBackend().failWith(wire.status(), wire.errorCode()));
    }

    /** FCM's legacy name for THIRD_PARTY_AUTH_ERROR, still answered for APNs certificate problems. */
    static FirebaseMessagingException apnsAuthError() {
        return capture(new MockFcmBackend().failWith(401, "APNS_AUTH_ERROR"));
    }

    static FirebaseMessagingException timeout() {
        return ioError(new IOException("Connection Timeout", new SocketTimeoutException("Read timed out")));
    }

    static FirebaseMessagingException ioError(IOException exception) {
        return capture(new MockFcmBackend().failWithIo(exception));
    }

    /** An HTTP error with no FCM detail, so no MessagingErrorCode. */
    static FirebaseMessagingException withoutDetail(int httpStatus) {
        return capture(new MockFcmBackend().failWithStatus(httpStatus));
    }

    private static FirebaseMessagingException capture(MockFcmBackend backend) {
        try (var gateway = backend.gateway()) {
            gateway.send(Message.builder().setToken("token-for-a-canned-error").build());
        } catch (FirebaseMessagingException exception) {
            return exception;
        }
        throw new IllegalStateException("The canned FCM answer did not fail");
    }

    private record Wire(int status, String errorCode) {
    }
}
