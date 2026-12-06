package com.app.notificationservice.push.infrastructure.config;

import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

import com.app.notificationservice.push.infrastructure.repository.PushDeliveryJpaRepository.PushDeliveryViewProjection;
import com.app.notificationservice.push.infrastructure.repository.PushDeliveryJpaRepository.PushGroupStatusProjection;

/**
 * Native image hints Spring AOT does not register for the push pipeline: Spring Data reads the class
 * files of the projections (delivery view, group push status) to order their properties ("Couldn't read
 * class metadata for interface ..." in the native image otherwise). The proxies themselves are registered
 * by Spring Data AOT.
 */
class PushRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        hints.resources().registerType(PushDeliveryViewProjection.class);
        hints.resources().registerType(PushGroupStatusProjection.class);
    }
}
