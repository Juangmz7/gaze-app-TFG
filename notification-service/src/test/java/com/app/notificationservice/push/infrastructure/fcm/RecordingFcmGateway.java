package com.app.notificationservice.push.infrastructure.fcm;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Gateway fake: records every FCM message the real adapter built (with whether a transaction was open and
 * the thread) and answers a message id, or the exception programmed for the token / for every message.
 */
final class RecordingFcmGateway implements FcmGateway {

    private final List<SentMessage> sent = new CopyOnWriteArrayList<>();
    private final Map<String, RuntimeException> runtimeFailures = new ConcurrentHashMap<>();
    private final Map<String, FirebaseMessagingException> failuresByToken = new ConcurrentHashMap<>();
    private final AtomicInteger sequence = new AtomicInteger();
    private volatile FirebaseMessagingException defaultFailure;

    @Override
    public String send(Message message) throws FirebaseMessagingException {
        var json = FcmMessageJson.toJson(message);
        var token = json.path("token").asString();
        sent.add(new SentMessage(message, TransactionSynchronizationManager.isActualTransactionActive(),
                Thread.currentThread().getName()));
        if (runtimeFailures.containsKey(token)) {
            throw runtimeFailures.get(token);
        }
        var failure = failuresByToken.getOrDefault(token, defaultFailure);
        if (failure != null) {
            throw failure;
        }
        return String.format("projects/test-project/messages/%d", sequence.incrementAndGet());
    }

    void failWith(FirebaseMessagingException failure) {
        defaultFailure = Objects.requireNonNull(failure);
    }

    void failWith(String token, FirebaseMessagingException failure) {
        failuresByToken.put(Objects.requireNonNull(token), Objects.requireNonNull(failure));
    }

    void throwFor(String token, RuntimeException failure) {
        runtimeFailures.put(Objects.requireNonNull(token), Objects.requireNonNull(failure));
    }

    List<SentMessage> sent() {
        return List.copyOf(sent);
    }

    void reset() {
        sent.clear();
        runtimeFailures.clear();
        failuresByToken.clear();
        defaultFailure = null;
    }

    record SentMessage(Message message, boolean transactionActive, String threadName) {
    }
}
