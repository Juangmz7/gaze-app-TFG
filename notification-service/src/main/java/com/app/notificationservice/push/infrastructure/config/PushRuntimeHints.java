package com.app.notificationservice.push.infrastructure.config;

import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

import com.app.notificationservice.push.infrastructure.repository.PushDeliveryJpaRepository.PushDeliveryViewProjection;

/**
 * Native image hints Spring AOT does not register for the push pipeline: Spring Data reads the class
 * file of the delivery view projection to order its properties ("Couldn't read class metadata for
 * interface ... PushDeliveryViewProjection" in the native image otherwise). The proxy itself is
 * registered by Spring Data AOT.
 */
class PushRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        hints.resources().registerType(PushDeliveryViewProjection.class);
    }
}
