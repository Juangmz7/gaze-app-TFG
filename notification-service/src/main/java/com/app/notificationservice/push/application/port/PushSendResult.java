package com.app.notificationservice.push.application.port;

/** Provider-agnostic outcome of one send; {@code reason} is a short text for {@code last_error} and logs. */
public record PushSendResult(PushSendStatus status, String reason) {

    public static final int MAX_REASON_LENGTH = 200;

    public PushSendResult {
        if (status == null) {
            throw new IllegalArgumentException("Push send status must not be null");
        }
        if (status != PushSendStatus.SENT && (reason == null || reason.isBlank())) {
            throw new IllegalArgumentException(String.format("A %s push result needs a reason", status));
        }
        if (reason != null && reason.length() > MAX_REASON_LENGTH) {
            reason = reason.substring(0, MAX_REASON_LENGTH);
        }
    }

    public static PushSendResult sent() {
        return new PushSendResult(PushSendStatus.SENT, null);
    }

    public static PushSendResult retryableFailure(String reason) {
        return new PushSendResult(PushSendStatus.RETRYABLE_FAILURE, reason);
    }

    public static PushSendResult invalidToken(String reason) {
        return new PushSendResult(PushSendStatus.INVALID_TOKEN, reason);
    }

    public static PushSendResult permanentFailure(String reason) {
        return new PushSendResult(PushSendStatus.PERMANENT_FAILURE, reason);
    }

    public static PushSendResult skipped(String reason) {
        return new PushSendResult(PushSendStatus.SKIPPED, reason);
    }
}
