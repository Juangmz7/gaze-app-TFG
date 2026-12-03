package com.app.notificationservice.push.application.port;

/**
 * Outbound port to the push provider. Callers never hold a database transaction or a RabbitMQ listener
 * thread while calling it. Implementations map every provider outcome to a {@link PushSendResult} and
 * should not throw; an exception counts as a retryable failure.
 */
public interface PushNotificationSender {

    PushSendResult send(PushMessage message);
}
