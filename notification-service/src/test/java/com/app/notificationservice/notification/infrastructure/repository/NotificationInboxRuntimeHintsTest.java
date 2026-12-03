package com.app.notificationservice.notification.infrastructure.repository;

import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationInboxRuntimeHintsTest {

    @Test
    void shouldShipTheClassFileOfTheInboxItemProjection() {
        var hints = new RuntimeHints();

        new NotificationInboxRuntimeHints().registerHints(hints, getClass().getClassLoader());

        assertThat(RuntimeHintsPredicates.resource().forResource(
                "com/app/notificationservice/notification/infrastructure/repository/"
                        + "NotificationGroupJpaRepository$NotificationInboxItemProjection.class")).accepts(hints);
    }
}
