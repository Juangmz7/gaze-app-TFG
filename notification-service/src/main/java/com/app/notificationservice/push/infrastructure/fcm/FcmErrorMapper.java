package com.app.notificationservice.push.infrastructure.fcm;

import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;

import com.app.notificationservice.push.application.port.PushSendResult;

/**
 * FCM error to provider-agnostic outcome. Only codes that prove the token is dead deactivate the device and
 * only codes that prove the message can never be accepted are final; everything else (outages, throttling,
 * timeouts, I/O, codes this SDK does not classify) is retried by the dispatcher with back-off up to
 * {@code max-attempts}. Reasons hold codes only, never the provider's message (it may echo the token).
 */
final class FcmErrorMapper {

    static final String REASON_PREFIX = "fcm ";
    static final String IO_REASON_PREFIX = "fcm I/O error ";

    PushSendResult map(FirebaseMessagingException exception) {
        var code = exception.getMessagingErrorCode();
        if (code == null) {
            return unclassified(exception);
        }
        return switch (code) {
            case UNREGISTERED, SENDER_ID_MISMATCH -> PushSendResult.invalidToken(reason(code));
            case INVALID_ARGUMENT, THIRD_PARTY_AUTH_ERROR -> PushSendResult.permanentFailure(reason(code));
            case UNAVAILABLE, INTERNAL, QUOTA_EXCEEDED -> PushSendResult.retryableFailure(reason(code));
            default -> PushSendResult.retryableFailure(reason(code));
        };
    }

    /**
     * No FCM error detail. Without an HTTP response it is a transport failure (connect / read timeout, reset,
     * unknown host); otherwise a bare HTTP error, reported with its status.
     */
    private static PushSendResult unclassified(FirebaseMessagingException exception) {
        var response = exception.getHttpResponse();
        if (response == null) {
            return PushSendResult.retryableFailure(String.format("%s%s", IO_REASON_PREFIX, exception.getErrorCode()));
        }
        return PushSendResult.retryableFailure(String.format("%s%s (HTTP %d)", REASON_PREFIX, exception.getErrorCode(),
                response.getStatusCode()));
    }

    private static String reason(MessagingErrorCode code) {
        return String.format("%s%s", REASON_PREFIX, code);
    }
}
