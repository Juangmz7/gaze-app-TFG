package com.app.notificationservice.shared.infrastructure.rabbitmq.config;

import org.springframework.aot.hint.BindingReflectionHintsRegistrar;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

/**
 * Native image hints for the events the listeners consume: the message converter builds them with
 * Jackson from the __TypeId__ mapping, which Spring AOT does not trace. Most of them are also
 * {@code EventMessage}s (see EventMessageRuntimeHints), but CommentUpdatedEvent has no envelope, so
 * every consumed class (record components, nested payloads) is registered here from the same list the
 * converter uses.
 */
class ConsumedEventRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        new BindingReflectionHintsRegistrar().registerReflectionHints(hints.reflection(),
                RabbitMQConfig.CONSUMED_EVENT_TYPES.toArray(Class<?>[]::new));
    }
}
