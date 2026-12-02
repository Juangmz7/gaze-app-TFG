package com.app.notificationservice.push.testutil;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.app.notificationservice.push.application.port.PushMessage;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.application.port.PushSendResult;

/**
 * Programmable sender for tests: records every call (with whether a transaction was open and the thread)
 * and answers the result programmed for the token, or the default one ({@code SENT}).
 */
public final class FakePushNotificationSender implements PushNotificationSender {

    private final List<SentPush> sent = new CopyOnWriteArrayList<>();
    private final Map<String, PushSendResult> resultsByToken = new ConcurrentHashMap<>();
    private volatile PushSendResult defaultResult = PushSendResult.sent();

    @Override
    public PushSendResult send(PushMessage message) {
        sent.add(new SentPush(
                message,
                TransactionSynchronizationManager.isActualTransactionActive(),
                Thread.currentThread().getName()));
        return resultsByToken.getOrDefault(message.token().value(), defaultResult);
    }

    public void respondWith(PushSendResult result) {
        defaultResult = Objects.requireNonNull(result);
    }

    public void respondWith(String token, PushSendResult result) {
        resultsByToken.put(Objects.requireNonNull(token), Objects.requireNonNull(result));
    }

    public List<SentPush> sent() {
        return List.copyOf(sent);
    }

    public List<PushMessage> messages() {
        return sent.stream().map(SentPush::message).toList();
    }

    public void reset() {
        sent.clear();
        resultsByToken.clear();
        defaultResult = PushSendResult.sent();
    }

    public record SentPush(PushMessage message, boolean transactionActive, String threadName) {
    }
}
