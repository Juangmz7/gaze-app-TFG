package com.app.notificationservice.push.application.port;

public enum PushSendStatus {
    /** The provider accepted the message. */
    SENT,
    /** Temporary failure (timeout, throttling, provider unavailable): try again later. */
    RETRYABLE_FAILURE,
    /** The provider says the token is no longer valid (app uninstalled, token rotated). */
    INVALID_TOKEN,
    /** The message will never be accepted (malformed, rejected payload): do not retry. */
    PERMANENT_FAILURE,
    /** Nothing was sent on purpose (push disabled): the delivery is closed without a provider call. */
    SKIPPED
}
