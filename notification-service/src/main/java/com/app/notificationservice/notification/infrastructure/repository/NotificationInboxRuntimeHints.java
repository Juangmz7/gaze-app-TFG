package com.app.notificationservice.notification.infrastructure.repository;

import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

/**
 * Native image hint Spring AOT does not register for the inbox reads: Spring Data reads the class file of
 * the item projection to order its properties ("Couldn't read class metadata" in the native image
 * otherwise), as for the push delivery view. The proxy itself is registered by Spring Data AOT.
 */
class NotificationInboxRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        hints.resources().registerType(NotificationGroupJpaRepository.NotificationInboxItemProjection.class);
    }
}
